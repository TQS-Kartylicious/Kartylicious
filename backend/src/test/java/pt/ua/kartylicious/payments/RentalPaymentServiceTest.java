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
  void authorizesUsingTheSavedCardToken() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    when(paymentPort.authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved"))
        .thenReturn(DepositAuthorizationOutcome.AUTHORIZED);

    service.authorize(ACCOUNT, OPERATION);

    verify(paymentPort).authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved");
  }

  @Test
  void rejectsAMissingCardWithoutCallingTheGateway() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.requireUsableToken(ACCOUNT))
        .isInstanceOf(MissingPaymentMethodException.class)
        .hasMessage("Add a payment method first.");

    verify(paymentPort, never()).authorizeSecurityDeposit(any(), any(), any());
  }

  @Test
  void acceptsACardExpiringThisMonth() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));

    assertThat(service.requireUsableToken(ACCOUNT)).isEqualTo("tok_saved");
  }

  @Test
  void acceptsACardExpiringNextMonth() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(1, 2027)));

    assertThat(service.requireUsableToken(ACCOUNT)).isEqualTo("tok_saved");
  }

  @Test
  void rejectsAnExpiredCardWithoutCallingTheGateway() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(11, 2026)));

    assertThatThrownBy(() -> service.requireUsableToken(ACCOUNT))
        .isInstanceOf(ExpiredPaymentMethodException.class)
        .hasMessage("Your payment method has expired. Update it first.");

    verify(paymentPort, never()).authorizeSecurityDeposit(any(), any(), any());
  }

  @Test
  void mapsInsufficientFundsToAPaymentDecline() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    when(paymentPort.authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved"))
        .thenReturn(DepositAuthorizationOutcome.INSUFFICIENT_FUNDS);

    assertThatThrownBy(() -> service.authorize(ACCOUNT, OPERATION))
        .isInstanceOf(PaymentDeclinedException.class)
        .hasMessage("Update your payment method");
  }

  @Test
  void mapsGenericDeclinedOutcomeToAPaymentDecline() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    when(paymentPort.authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved"))
        .thenReturn(DepositAuthorizationOutcome.DECLINED);

    assertThatThrownBy(() -> service.authorize(ACCOUNT, OPERATION))
        .isInstanceOf(PaymentDeclinedException.class)
        .hasMessage("Update your payment method");
  }

  @Test
  void propagatesPaymentGatewayOutage() {
    when(repository.findByAccountId(ACCOUNT)).thenReturn(Optional.of(method(12, 2026)));
    when(paymentPort.authorizeSecurityDeposit(ACCOUNT, OPERATION, "tok_saved"))
        .thenThrow(new PaymentServiceUnavailableException());

    assertThatThrownBy(() -> service.authorize(ACCOUNT, OPERATION))
        .isInstanceOf(PaymentServiceUnavailableException.class)
        .hasMessage("Payment service unavailable. Please try again later.");
  }

  @Test
  void mapsPaymentMethodStoreOutageToServiceUnavailable() {
    when(repository.findByAccountId(ACCOUNT))
        .thenThrow(new DataAccessResourceFailureException("synthetic outage"));

    assertThatThrownBy(() -> service.requireUsableToken(ACCOUNT))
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
