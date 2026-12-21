package pt.ua.kartylicious.bookings.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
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
import pt.ua.kartylicious.bookings.PaymentMethodValidationException;
import pt.ua.kartylicious.bookings.port.PaymentPort.AuthorizationRequest;
import pt.ua.kartylicious.payments.AuthorizationStatus;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentCustomerEntity;
import pt.ua.kartylicious.payments.persistence.PaymentInstrumentEntity;
import pt.ua.kartylicious.payments.persistence.PaymentStore;

@ExtendWith(MockitoExtension.class)
class SimulatedPaymentAdapterTest {
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");
  private static final UUID USER = UUID.randomUUID();

  @Mock private PaymentStore store;

  private SimulatedPaymentAdapter adapter;

  @BeforeEach
  void setUp() {
    adapter = new SimulatedPaymentAdapter(
        store, Clock.fixed(NOW, ZoneOffset.UTC), UUID.randomUUID().toString());
    lenient()
        .when(store.findCustomer(any()))
        .thenReturn(Optional.of(new PaymentCustomerEntity(USER, "simulated", "sim_cus", NOW)));
    lenient()
        .when(store.lockOrCreateCustomer(any(), any(), any()))
        .thenReturn(new PaymentCustomerEntity(USER, "simulated", "sim_cus", NOW));
    lenient().when(store.findInstrumentByProviderMethod(any(), any())).thenReturn(Optional.empty());
    lenient()
        .when(store.saveInstrument(any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void theSetupSessionCarriesOnlySyntheticBrandLastFourAndExpiry() {
    var session = adapter.createSetupSession(USER);

    assertThat(session.provider()).isEqualTo("simulated");
    assertThat(session.setupIntentId()).isEqualTo("simsetup_visa_4242_12_2099");
    assertThat(session.clientSecret()).isNull();
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void updatingAnExistingSyntheticVisaOffersTheSyntheticMastercard() {
    when(store.findActiveInstrument(USER))
        .thenReturn(
            Optional.of(
                new PaymentInstrumentEntity(
                    UUID.randomUUID(),
                    USER,
                    "simulated",
                    "simulated-method",
                    "Visa",
                    "4242",
                    12,
                    2099,
                    NOW)));

    var session = adapter.createSetupSession(USER);

    assertThat(session.setupIntentId()).isEqualTo("simsetup_mastercard_4444_12_2099");
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void completingASetupStoresAMaskedInstrumentWithoutPANOrCVV() {
    var summary = adapter.completeSetup(USER, "simsetup_visa_4242_12_2099").orElseThrow();

    assertThat(summary.brand()).isEqualTo("Visa");
    assertThat(summary.lastFour()).isEqualTo("4242");
    assertThat(summary.expirationMonth()).isEqualTo(12);
    assertThat(summary.expirationYear()).isEqualTo(2099);
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void aPanLikeSetupTokenIsRejected() {
    assertThatThrownBy(() -> adapter.completeSetup(USER, "4111111111111111"))
        .isInstanceOf(PaymentMethodValidationException.class);
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void theConfiguredDeclineUserCannotAuthorizeADeposit() {
    var declining = new SimulatedPaymentAdapter(
        store, Clock.fixed(NOW, ZoneOffset.UTC), USER.toString());

    var result =
        declining.authorizeDeposit(
            new AuthorizationRequest(
                UUID.randomUUID(), USER, null, null, 1, 2000, "eur", "key"));

    assertThat(result.authorized()).isFalse();
    assertThat(result.unknown()).isFalse();
    assertThat(result.providerStatus()).isEqualTo("declined");
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void captureAboveTheAuthorizedAmountIsRejected() {
    var authorization = authorization(2000, AuthorizationStatus.AUTHORIZED);
    when(store.findAuthorizationByProviderIntent("simulated", "pi_1"))
        .thenReturn(Optional.of(authorization));

    var result = adapter.captureDeposit("pi_1", 2500, "capture-key");

    assertThat(result.succeeded()).isFalse();
    assertThat(result.failureCategory()).isEqualTo("amount_mismatch");
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void retrievingACapturedAuthorizationReportsTheCapturedAmountForRecovery() {
    var authorization = authorization(2000, AuthorizationStatus.CAPTURED);
    when(store.findAuthorizationByProviderIntent("simulated", "pi_1"))
        .thenReturn(Optional.of(authorization));

    var result = adapter.retrieveAuthorization("pi_1");

    assertThat(result.authorized()).isFalse();
    assertThat(result.providerStatus()).isEqualTo("succeeded");
    assertThat(result.amountReceivedMinor()).isEqualTo(2000);
  }

  private AuthorizationEntity authorization(long amountMinor, AuthorizationStatus status) {
    return new AuthorizationEntity(
        UUID.randomUUID(),
        UUID.randomUUID(),
        USER,
        null,
        null,
        1,
        amountMinor,
        "eur",
        "simulated",
        "pi_1",
        status == AuthorizationStatus.CAPTURED ? "succeeded" : "requires_capture",
        status,
        NOW.plusSeconds(3600),
        NOW);
  }
}
