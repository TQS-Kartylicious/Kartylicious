package pt.ua.kartylicious.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentPort.ChargeResult;
import pt.ua.kartylicious.bookings.port.PaymentPort.OffSessionChargeRequest;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentOperationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentStore;
import pt.ua.kartylicious.payments.persistence.SettlementEntity;

@ExtendWith(MockitoExtension.class)
class SettlementServiceTest {
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");
  private static final UUID USER = UUID.randomUUID();
  private static final UUID RIDE = UUID.randomUUID();
  private static final UUID AUTHORIZATION = UUID.randomUUID();

  @Mock private PaymentPort paymentPort;
  @Mock private DepositAuthorizationService deposits;
  @Mock private PaymentTransactionRunner transactions;

  private InMemoryStore store;
  private SettlementService settlements;
  private AuthorizationEntity authorization;

  @BeforeEach
  void setUp() {
    store = new InMemoryStore();
    var properties = new PaymentProperties();
    properties.setCurrency("eur");
    settlements =
        new SettlementService(
            paymentPort,
            store,
            deposits,
            transactions,
            Clock.fixed(NOW, ZoneOffset.UTC),
            properties);
    authorization = authorization(2000, NOW.plusSeconds(3600));
    store.authorizations.put(AUTHORIZATION, authorization);
    lenient().when(paymentPort.providerName()).thenReturn("simulated");
    lenient()
        .when(transactions.write(any()))
        .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
    lenient()
        .doAnswer(
            invocation -> {
              ((Runnable) invocation.getArgument(0)).run();
              return null;
            })
        .when(transactions)
        .writeVoid(any());
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void twelveEuroFareCapturesTwelveAndReleasesEightFromTheTwentyEuroDeposit() {
    when(paymentPort.captureDeposit(any(), eq(1200L), any()))
        .thenReturn(ChargeResult.succeeded(1200, "pi_1", "succeeded"));

    var outcome = settlements.settle(RIDE, USER, RIDE, 1200);

    assertThat(outcome.settled()).isTrue();
    assertThat(outcome.settlement().getStatus()).isEqualTo(SettlementStatus.SETTLED);
    assertThat(outcome.settlement().getDepositCapturedMinor()).isEqualTo(1200);
    assertThat(outcome.settlement().getReleasedMinor()).isEqualTo(800);
    assertThat(outcome.settlement().getPaidMinor()).isEqualTo(1200);
    verify(paymentPort).captureDeposit(any(), eq(1200L), any());
    verify(paymentPort, never()).chargeOffSession(any());
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void twentyEuroFareCapturesTheWholeDeposit() {
    when(paymentPort.captureDeposit(any(), eq(2000L), any()))
        .thenReturn(ChargeResult.succeeded(2000, "pi_1", "succeeded"));

    var outcome = settlements.settle(RIDE, USER, RIDE, 2000);

    assertThat(outcome.settled()).isTrue();
    assertThat(outcome.settlement().getDepositCapturedMinor()).isEqualTo(2000);
    assertThat(outcome.settlement().getReleasedMinor()).isZero();
    assertThat(outcome.settlement().getAdditionalChargeMinor()).isZero();
    verify(paymentPort, never()).chargeOffSession(any());
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void zeroFareReleasesTheEntireAuthorizedDeposit() {
    when(deposits.release(authorization.getAttemptId(), AUTHORIZATION)).thenReturn(true);

    var outcome = settlements.settle(RIDE, USER, RIDE, 0);

    assertThat(outcome.settled()).isTrue();
    assertThat(outcome.settlement().getDepositCapturedMinor()).isZero();
    assertThat(outcome.settlement().getReleasedMinor()).isEqualTo(2000L);
    verify(deposits).release(authorization.getAttemptId(), AUTHORIZATION);
    verify(paymentPort, never()).captureDeposit(any(), anyLong(), any());
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void twentySevenEuroFareCapturesTwentyAndChargesSevenOffSession() {
    when(paymentPort.captureDeposit(any(), eq(2000L), any()))
        .thenReturn(ChargeResult.succeeded(2000, "pi_1", "succeeded"));
    when(paymentPort.chargeOffSession(any()))
        .thenReturn(ChargeResult.succeeded(700, "pi_2", "succeeded"));

    var outcome = settlements.settle(RIDE, USER, RIDE, 2700);

    assertThat(outcome.settled()).isTrue();
    assertThat(outcome.settlement().getDepositCapturedMinor()).isEqualTo(2000);
    assertThat(outcome.settlement().getAdditionalChargeMinor()).isEqualTo(700);
    assertThat(outcome.settlement().getReleasedMinor()).isZero();
    assertThat(outcome.settlement().getPaidMinor()).isEqualTo(2700);
    verify(paymentPort).chargeOffSession(any(OffSessionChargeRequest.class));
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void settlingTheSameRideTwiceNeverDoubleCaptures() {
    when(paymentPort.captureDeposit(any(), eq(1200L), any()))
        .thenReturn(ChargeResult.succeeded(1200, "pi_1", "succeeded"));

    settlements.settle(RIDE, USER, RIDE, 1200);
    var replay = settlements.settle(RIDE, USER, RIDE, 1200);

    assertThat(replay.settled()).isTrue();
    verify(paymentPort, times(1)).captureDeposit(any(), anyLong(), any());
    verify(paymentPort, never()).chargeOffSession(any());
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void expiredAuthorizationIsReconciledAndChargedInFullOffSession() {
    authorization.markReleased(NOW);
    when(paymentPort.retrieveAuthorization(any()))
        .thenReturn(PaymentPort.AuthorizationResult.declined("pi_1", "canceled"));
    when(paymentPort.chargeOffSession(any()))
        .thenReturn(ChargeResult.succeeded(1200, "pi_2", "succeeded"));

    var outcome = settlements.settle(RIDE, USER, RIDE, 1200);

    assertThat(outcome.settled()).isTrue();
    assertThat(outcome.settlement().getAdditionalChargeMinor()).isEqualTo(1200);
    assertThat(outcome.settlement().getDepositCapturedMinor()).isZero();
    verify(paymentPort).retrieveAuthorization(any());
    verify(paymentPort).chargeOffSession(any());
    verify(paymentPort, never()).captureDeposit(any(), anyLong(), any());
    assertThat(store.operations.get("ride:" + RIDE + ":full-fare:1200").getType())
        .isEqualTo(PaymentOperationType.FULL_FARE_RECOVERY_CHARGE);
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void failedAdditionalChargeLeavesTheSettlementPendingWithoutLosingTheRide() {
    when(paymentPort.captureDeposit(any(), eq(2000L), any()))
        .thenReturn(ChargeResult.succeeded(2000, "pi_1", "succeeded"));
    when(paymentPort.chargeOffSession(any()))
        .thenReturn(ChargeResult.failed(null, "declined", "card_declined"));

    var outcome = settlements.settle(RIDE, USER, RIDE, 2700);

    assertThat(outcome.settled()).isFalse();
    assertThat(outcome.settlement().getStatus()).isEqualTo(SettlementStatus.PARTIALLY_PAID);
    assertThat(outcome.settlement().getDepositCapturedMinor()).isEqualTo(2000);
    assertThat(outcome.settlement().getPaidMinor()).isEqualTo(2000);
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void ambiguousCaptureIsPersistedForReconciliationInsteadOfBeingRetriedBlindly() {
    when(paymentPort.captureDeposit(any(), anyLong(), any()))
        .thenReturn(ChargeResult.unknown("pi_1"));

    var outcome = settlements.settle(RIDE, USER, RIDE, 1200);

    assertThat(outcome.settled()).isFalse();
    assertThat(outcome.settlement().getStatus()).isEqualTo(SettlementStatus.PENDING);
    assertThat(outcome.settlement().getFailureCategory()).isEqualTo("reconciliation_required");
    verify(paymentPort, never()).chargeOffSession(any());
  }

  private AuthorizationEntity authorization(long amountMinor, Instant captureBefore) {
    return new AuthorizationEntity(
        AUTHORIZATION,
        UUID.randomUUID(),
        USER,
        null,
        RIDE,
        1,
        amountMinor,
        "eur",
        "simulated",
        "pi_1",
        "requires_capture",
        AuthorizationStatus.AUTHORIZED,
        captureBefore,
        NOW);
  }

  /** Minimal in-memory persistence so the fare rules can be tested without a database. */
  private static final class InMemoryStore extends PaymentStore {
    private final Map<UUID, SettlementEntity> settlements = new HashMap<>();
    private final Map<UUID, AuthorizationEntity> authorizations = new HashMap<>();
    private final Map<String, PaymentOperationEntity> operations = new HashMap<>();

    private InMemoryStore() {
      super(null, null, null, null, null, null, null);
    }

    @Override
    public Optional<SettlementEntity> findSettlement(UUID rideId) {
      return Optional.ofNullable(settlements.get(rideId));
    }

    @Override
    public SettlementEntity saveSettlement(SettlementEntity settlement) {
      settlements.put(settlement.getRideId(), settlement);
      return settlement;
    }

    @Override
    public Optional<AuthorizationEntity> findAuthorization(UUID authorizationId) {
      return Optional.ofNullable(authorizations.get(authorizationId));
    }

    @Override
    public Optional<AuthorizationEntity> currentAuthorizationForRide(UUID rideId) {
      return authorizations.values().stream()
          .filter(authorization -> rideId.equals(authorization.getRideId()))
          .findFirst();
    }

    @Override
    public Optional<AuthorizationEntity> currentAuthorizationForBooking(UUID bookingId) {
      return authorizations.values().stream()
          .filter(authorization -> bookingId.equals(authorization.getBookingId()))
          .findFirst();
    }

    @Override
    public AuthorizationEntity saveAuthorization(AuthorizationEntity authorization) {
      authorizations.put(authorization.getId(), authorization);
      return authorization;
    }

    @Override
    public Optional<PaymentOperationEntity> findOperationByKey(String idempotencyKey) {
      return Optional.ofNullable(operations.get(idempotencyKey));
    }

    @Override
    public Optional<PaymentOperationEntity> findOperation(UUID operationId) {
      return operations.values().stream()
          .filter(operation -> operation.getId().equals(operationId))
          .findFirst();
    }

    @Override
    public PaymentOperationEntity saveOperation(PaymentOperationEntity operation) {
      operations.put(operation.getIdempotencyKey(), operation);
      return operation;
    }
  }
}
