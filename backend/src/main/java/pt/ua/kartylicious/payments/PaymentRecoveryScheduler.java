package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.payments.persistence.PaymentStore;
import pt.ua.kartylicious.rides.RideStatus;
import pt.ua.kartylicious.rides.port.RideRepository;

/**
 * Resumes attempts that were persisted before a provider call and never reached a terminal state,
 * and retries unfinished ride settlements. The worker only reconciles, compensates or retries
 * settlement; it never finalizes a booking or ride on behalf of a client, so a caller can safely
 * retry with the same Idempotency-Key.
 */
@Component
@ConditionalOnProperty(
    name = "payment.recovery.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class PaymentRecoveryScheduler {
  private static final Logger LOGGER = LoggerFactory.getLogger(PaymentRecoveryScheduler.class);
  private static final String OWNER = "payment-recovery";
  private static final int BATCH_SIZE = 50;

  private final PaymentStore store;
  private final PaymentAttemptService attempts;
  private final DepositAuthorizationService deposits;
  private final SettlementService settlements;
  private final RideRepository rides;
  private final Clock clock;

  public PaymentRecoveryScheduler(
      PaymentStore store,
      PaymentAttemptService attempts,
      DepositAuthorizationService deposits,
      SettlementService settlements,
      RideRepository rides,
      Clock clock) {
    this.store = store;
    this.attempts = attempts;
    this.deposits = deposits;
    this.settlements = settlements;
    this.rides = rides;
    this.clock = clock;
  }

  @Scheduled(
      initialDelayString = "${payment.recovery.initial-delay:45s}",
      fixedDelayString = "${payment.recovery.interval:60s}")
  public void recover() {
    recoverAttempts();
    recoverSettlements();
  }

  private void recoverAttempts() {
    for (UUID attemptId : store.recoverableAttempts(clock.instant(), BATCH_SIZE)) {
      try {
        attempts.lease(attemptId, OWNER, Duration.ofMinutes(2));
      } catch (RuntimeException occupied) {
        continue;
      }
      try {
        var attempt = store.findAttempt(attemptId).orElse(null);
        if (attempt == null) {
          continue;
        }
        switch (attempt.getState()) {
          case AUTHORIZATION_PENDING, RECONCILIATION_REQUIRED ->
              deposits.authorize(attemptId);
          case COMPENSATION_PENDING, CANCELLATION_PENDING -> compensate(attemptId);
          default -> {
            // Other states are driven by a client retry or a webhook.
          }
        }
      } catch (RuntimeException exception) {
        LOGGER.warn("Payment recovery failed for attempt {}", attemptId, exception);
      } finally {
        try {
          attempts.clearLease(attemptId);
        } catch (RuntimeException ignored) {
          // A lost lease is reclaimed after its expiry.
        }
      }
    }
  }

  private void compensate(UUID attemptId) {
    var authorization = store.currentAuthorizationForAttempt(attemptId).orElse(null);
    if (authorization == null) {
      attempts.transition(attemptId, PaymentAttemptState.COMPENSATED);
      return;
    }
    deposits.release(attemptId, authorization.getId());
  }

  private void recoverSettlements() {
    for (var settlement : store.recoverableSettlements(BATCH_SIZE)) {
      try {
        var ride = rides.lockById(settlement.getRideId()).orElse(null);
        if (ride == null
            || ride.status() != RideStatus.COMPLETED
            || ride.finalCharge() == null) {
          continue;
        }
        settlements.settle(
            ride.id(),
            ride.userId(),
            ride.paymentAuthorizationId(),
            PaymentPort.toMinorUnits(ride.finalCharge()));
      } catch (RuntimeException exception) {
        LOGGER.warn(
            "Settlement recovery failed for ride {}. The settlement stays retryable.",
            settlement.getRideId(),
            exception);
      }
    }
  }
}
