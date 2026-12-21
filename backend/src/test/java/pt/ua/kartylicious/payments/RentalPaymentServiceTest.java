package pt.ua.kartylicious.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import app.getxray.xray.junit.customjunitxml.annotations.XrayTest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import pt.ua.kartylicious.bookings.port.DepositAuthorizationOutcome;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentServiceUnavailableException;
import pt.ua.kartylicious.payments.port.PaymentMethodRepository;

@ExtendWith(MockitoExtension.class)
class RentalPaymentServiceTest {
  private static final UUID ACCOUNT = UUID.fromString("00000000-0000-0000-0000-000000000501");
  private static final UUID OPERATION =
      UUID.fromString("10000000-0000-0000-0000-000000000501");
  private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

  @Mock private PaymentMethodRepository repository;
  @Mock private PaymentPort paymentPort;

  private RentalPaymentService service;

  @BeforeEach
  void setUp() {
    service =
        new RentalPaymentService(
            repository, paymentPort, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  @Requirement("KARTY-42")
  void authorizesUsingTheSavedCardToken() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    when(paymentPort.authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved"))
        .thenReturn(DepositAuthorizationOutcome.AUTHORIZED);

    service.authorize(service.requireUsableMethod(ACCOUNT), OPERATION);

    verify(paymentPort).authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved");
    verify(paymentPort, never()).captureFinalCharge(any(), any(), any(), any());
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsACardThatExpiredWhileWaitingForTheKart() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    var card = service.requireUsableMethod(ACCOUNT);
    var january = Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC);
    var afterWait = new RentalPaymentService(repository, paymentPort, january);

    assertThatThrownBy(() -> afterWait.authorize(card, OPERATION))
        .isInstanceOf(ExpiredPaymentMethodException.class);
    verify(paymentPort, never()).authorizeSecurityDeposit(any(), any(), any());
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsAMissingCardWithoutCallingTheGateway() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.requireUsableMethod(ACCOUNT))
        .isInstanceOf(MissingPaymentMethodException.class)
        .hasMessage("Add a payment method first.");

    verify(paymentPort, never()).authorizeSecurityDeposit(any(), any(), any());
  }

  @Test
  @Requirement("KARTY-42")
  void acceptsACardExpiringThisMonth() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));

    assertThat(service.requireUsableMethod(ACCOUNT).token()).isEqualTo("tok_saved");
  }

  @Test
  @Requirement("KARTY-42")
  void acceptsACardExpiringNextMonth() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(1, 2027)));

    assertThat(service.requireUsableMethod(ACCOUNT).token()).isEqualTo("tok_saved");
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsAnExpiredCardWithoutCallingTheGateway() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(11, 2026)));

    assertThatThrownBy(() -> service.requireUsableMethod(ACCOUNT))
        .isInstanceOf(ExpiredPaymentMethodException.class)
        .hasMessage("Your payment method has expired. Update it first.");

    verify(paymentPort, never()).authorizeSecurityDeposit(any(), any(), any());
  }

  @Test
  @Requirement("KARTY-42")
  void mapsInsufficientFundsToAPaymentDecline() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    when(paymentPort.authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved"))
        .thenReturn(DepositAuthorizationOutcome.INSUFFICIENT_FUNDS);

    var card = service.requireUsableMethod(ACCOUNT);
    assertThatThrownBy(() -> service.authorize(card, OPERATION))
        .isInstanceOf(PaymentDeclinedException.class)
        .hasMessage("Update your payment method");
  }

  @Test
  @Requirement("KARTY-42")
  void mapsGenericDeclinedOutcomeToAPaymentDecline() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    when(paymentPort.authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved"))
        .thenReturn(DepositAuthorizationOutcome.DECLINED);

    var card = service.requireUsableMethod(ACCOUNT);
    assertThatThrownBy(() -> service.authorize(card, OPERATION))
        .isInstanceOf(PaymentDeclinedException.class)
        .hasMessage("Update your payment method");
  }

  @Test
  @Requirement("KARTY-42")
  void propagatesPaymentGatewayOutage() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    when(paymentPort.authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved"))
        .thenThrow(new PaymentServiceUnavailableException());

    var card = service.requireUsableMethod(ACCOUNT);
    assertThatThrownBy(() -> service.authorize(card, OPERATION))
        .isInstanceOf(PaymentServiceUnavailableException.class)
        .hasMessage("Payment service unavailable. Please try again later.");
  }

  @Test
  @Requirement("KARTY-42")
  void mapsPaymentMethodStoreOutageToServiceUnavailable() {
    when(repository.findByAccountId(ACCOUNT))
        .thenThrow(new DataAccessResourceFailureException("synthetic outage"));

    assertThatThrownBy(() -> service.requireUsableMethod(ACCOUNT))
        .isInstanceOf(PaymentServiceUnavailableException.class)
        .hasMessage("Payment service unavailable. Please try again later.");
    verify(paymentPort, never()).authorizeSecurityDeposit(any(), any(), any());
  }

  @Test
  @Requirement("KARTY-42")
  @XrayTest(summary = "KARTY-42: Deposit lookup outage maps to service unavailable")
  void mapsAuthorizedDepositLookupOutageToServiceUnavailable() {
    when(paymentPort.hasAuthorizedDeposit(ACCOUNT, OPERATION))
        .thenThrow(new DataAccessResourceFailureException("synthetic outage"));

    assertThatThrownBy(() -> service.hasAuthorizedDeposit(ACCOUNT, OPERATION))
        .isInstanceOf(PaymentServiceUnavailableException.class)
        .hasMessage("Payment service unavailable. Please try again later.");
  }

  private PaymentMethod method(int expiryMonth, int expiryYear) {
    return new PaymentMethod(
        UUID.fromString("20000000-0000-0000-0000-000000000501"),
        ACCOUNT,
        "tok_saved",
        "Visa",
        "4242",
        expiryMonth,
        expiryYear,
        0L,
        NOW,
        NOW);
  }
}
