package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import pt.ua.kartylicious.payments.persistence.PaymentAttemptEntity;
import pt.ua.kartylicious.payments.persistence.PaymentStore;

/** Durable attempt lifecycle. All state changes go through the explicit transition table. */
@Service
public class PaymentAttemptService {
  private final PaymentStore store;
  private final PaymentTransactionRunner transactions;
  private final Clock clock;

  public PaymentAttemptService(
      PaymentStore store, PaymentTransactionRunner transactions, Clock clock) {
    this.store = store;
    this.transactions = transactions;
    this.clock = clock;
  }

  public PaymentAttemptEntity createOrResume(
      UUID userId,
      String idempotencyKey,
      String payloadHash,
      PaymentAttemptType type,
      String hubId,
      String kartId,
      long depositAmountMinor,
      UUID proposedId) {
    return transactions.write(
        () -> {
          var existing = store.findAttemptByKey(userId, idempotencyKey);
          if (existing.isPresent()) {
            if (!existing.get().getPayloadHash().equals(payloadHash)
                || existing.get().getType() != type) {
              throw new IdempotencyConflictException();
            }
            return existing.get();
          }
          try {
            return store.saveAttempt(
                new PaymentAttemptEntity(
                    proposedId, userId, idempotencyKey, payloadHash, type, hubId, kartId,
                    depositAmountMinor, clock.instant()));
          } catch (RuntimeException exception) {
            // The unique constraint won a concurrent race: resume the winner.
            var winner = store.findAttemptByKey(userId, idempotencyKey);
            if (winner.isPresent()
                && winner.get().getPayloadHash().equals(payloadHash)
                && winner.get().getType() == type) {
              return winner.get();
            }
            throw exception;
          }
        });
  }

  public PaymentAttemptEntity createOrResume(
      UUID userId,
      String idempotencyKey,
      String payloadHash,
      PaymentAttemptType type,
      String hubId,
      String kartId,
      UUID proposedId) {
    return createOrResume(
        userId,
        idempotencyKey,
        payloadHash,
        type,
        hubId,
        kartId,
        DepositAmount.DEFAULT_MINOR,
        proposedId);
  }

  public Optional<PaymentAttemptEntity> find(UUID attemptId) {
    return store.findAttempt(attemptId);
  }

  public Optional<PaymentAttemptEntity> findByKey(UUID userId, String idempotencyKey) {
    return store.findAttemptByKey(userId, idempotencyKey);
  }

  public PaymentAttemptEntity lock(UUID attemptId) {
    return store.lockAttempt(attemptId).orElseThrow(AttemptNotFoundException::new);
  }

  public PaymentAttemptEntity transition(UUID attemptId, PaymentAttemptState next) {
    return transactions.write(
        () -> {
          var attempt = lock(attemptId);
          attempt.transitionTo(next, clock.instant());
          return store.saveAttempt(attempt);
        });
  }

  public PaymentAttemptEntity attachAuthorization(UUID attemptId, UUID authorizationId) {
    return transactions.write(
        () -> {
          var attempt = lock(attemptId);
          attempt.attachAuthorization(authorizationId, clock.instant());
          return store.saveAttempt(attempt);
        });
  }

  public PaymentAttemptEntity attachBooking(UUID attemptId, UUID bookingId) {
    return transactions.write(
        () -> {
          var attempt = lock(attemptId);
          attempt.attachBooking(bookingId, clock.instant());
          return store.saveAttempt(attempt);
        });
  }

  public PaymentAttemptEntity attachRide(UUID attemptId, UUID rideId) {
    return transactions.write(
        () -> {
          var attempt = lock(attemptId);
          attempt.attachRide(rideId, clock.instant());
          return store.saveAttempt(attempt);
        });
  }

  /** Reserved rides reuse the booking authorization without creating a second deposit. */
  public PaymentAttemptEntity markReservedAuthorization(UUID attemptId, UUID authorizationId) {
    return transactions.write(
        () -> {
          var attempt = lock(attemptId);
          if (attempt.getState() == PaymentAttemptState.CREATED) {
            attempt.transitionTo(PaymentAttemptState.AUTHORIZATION_PENDING, clock.instant());
          }
          if (attempt.getState() == PaymentAttemptState.AUTHORIZATION_PENDING) {
            attempt.transitionTo(PaymentAttemptState.AUTHORIZED, clock.instant());
          }
          attempt.attachAuthorization(authorizationId, clock.instant());
          return store.saveAttempt(attempt);
        });
  }

  public PaymentAttemptEntity remember(UUID attemptId, String recoveryInfo) {
    return transactions.write(
        () -> {
          var attempt = lock(attemptId);
          attempt.recoveryInfo(recoveryInfo);
          return store.saveAttempt(attempt);
        });
  }

  public PaymentAttemptEntity lease(UUID attemptId, String owner, java.time.Duration duration) {
    return transactions.write(
        () -> {
          var attempt = lock(attemptId);
          var now = clock.instant();
          attempt.lease(owner, now.plus(duration));
          return store.saveAttempt(attempt);
        });
  }

  public PaymentAttemptEntity clearLease(UUID attemptId) {
    return transactions.write(
        () -> {
          var attempt = lock(attemptId);
          attempt.clearLease();
          return store.saveAttempt(attempt);
        });
  }

  public Instant now() {
    return clock.instant();
  }

  public static class IdempotencyConflictException extends RuntimeException {
    public IdempotencyConflictException() {
      super("This Idempotency-Key was already used with a different request.");
    }
  }

  public static class AttemptNotFoundException extends RuntimeException {
    public AttemptNotFoundException() {
      super("Payment attempt not found.");
    }
  }
}
