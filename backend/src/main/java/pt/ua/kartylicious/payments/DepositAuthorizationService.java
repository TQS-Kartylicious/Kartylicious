package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentPort.AuthorizationRequest;
import pt.ua.kartylicious.bookings.port.PaymentPort.AuthorizationResult;
import pt.ua.kartylicious.bookings.port.PaymentPort.ReleaseResult;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentAttemptEntity;
import pt.ua.kartylicious.payments.persistence.PaymentOperationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentStore;

/** Creates durable authorization attempts and reconciles them with the provider. */
@Service
public class DepositAuthorizationService {
  private final PaymentPort paymentPort;
  private final PaymentStore store;
  private final PaymentAttemptService attempts;
  private final PaymentTransactionRunner transactions;
  private final Clock clock;
  private final PaymentProperties properties;

  public DepositAuthorizationService(
      PaymentPort paymentPort,
      PaymentStore store,
      PaymentAttemptService attempts,
      PaymentTransactionRunner transactions,
      Clock clock,
      PaymentProperties properties) {
    this.paymentPort = paymentPort;
    this.store = store;
    this.attempts = attempts;
    this.transactions = transactions;
    this.clock = clock;
    this.properties = properties;
  }

  public DepositOutcome authorize(UUID attemptId) {
    var attempt = attempts.find(attemptId).orElseThrow(
        PaymentAttemptService.AttemptNotFoundException::new);
    if (attempt.getState().terminal()) {
      throw new IllegalStateException("Payment attempt is already " + attempt.getState() + ".");
    }
    var current = store.currentAuthorizationForAttempt(attemptId).orElse(null);
    if (current != null && current.getStatus() == AuthorizationStatus.AUTHORIZED) {
      return new DepositOutcome(
          current,
          AuthorizationResult.authorized(
              current.getProviderIntentId(), current.getProviderStatus(),
              current.getCaptureBefore()));
    }
    if (current != null
        && (current.getStatus() == AuthorizationStatus.REQUIRES_ACTION
            || current.getStatus() == AuthorizationStatus.UNKNOWN)) {
      return reconcile(attemptId, current.getId());
    }

    var preparation = prepare(attemptId);
    AuthorizationResult result;
    try {
      result =
          paymentPort.authorizeDeposit(
              new AuthorizationRequest(
                  attemptId,
                  preparation.attempt().getUserId(),
                  preparation.attempt().getBookingId(),
                  preparation.attempt().getRideId(),
                  preparation.authorization().getGeneration(),
                  preparation.attempt().getDepositAmountMinor(),
                  properties.getCurrency(),
                  preparation.operation().getIdempotencyKey()));
    } catch (RuntimeException exception) {
      result = AuthorizationResult.unknown(null);
    }
    return persist(attemptId, preparation.authorization().getId(), preparation.operation().getId(),
        result);
  }

  /** Creates a new authorization generation and only then cancels the previous one. */
  public DepositOutcome renew(UUID attemptId) {
    var preparation =
        transactions.write(
            () -> {
              var attempt = attempts.lock(attemptId);
              var current =
                  store
                      .currentAuthorizationForAttempt(attemptId)
                      .orElseThrow(() -> new IllegalStateException("No authorization to renew."));
              if (current.getStatus() != AuthorizationStatus.AUTHORIZED) {
                throw new IllegalStateException("Only an authorized deposit can be renewed.");
              }
              var now = clock.instant();
              var latestGeneration =
                  store
                      .latestAuthorizationForAttempt(attemptId)
                      .map(AuthorizationEntity::getGeneration)
                      .orElse(current.getGeneration());
              var generation = latestGeneration + 1;
              var authorization =
                  store.saveAuthorization(
                      new AuthorizationEntity(
                          UUID.randomUUID(),
                          attemptId,
                          attempt.getUserId(),
                          attempt.getBookingId(),
                          attempt.getRideId(),
                          generation,
                          current.getAmountMinor(),
                          current.getCurrency(),
                          paymentPort.providerName(),
                          null,
                          "pending",
                          AuthorizationStatus.PENDING,
                          null,
                          now));
              var key = attemptId + ":renew:" + generation;
              var operation =
                  store.saveOperation(
                      new PaymentOperationEntity(
                          UUID.randomUUID(),
                          attemptId,
                          attempt.getBookingId(),
                          attempt.getRideId(),
                          PaymentOperationType.RENEW_AUTHORIZATION,
                          generation,
                          current.getAmountMinor(),
                          current.getCurrency(),
                          key,
                          paymentPort.providerName(),
                          now));
              return new Preparation(
                  attempt, authorization, operation, current.getId());
            });

    AuthorizationResult result;
    try {
      result =
          paymentPort.authorizeDeposit(
              new AuthorizationRequest(
                  attemptId,
                  preparation.attempt().getUserId(),
                  preparation.attempt().getBookingId(),
                  preparation.attempt().getRideId(),
                  preparation.authorization().getGeneration(),
                  preparation.authorization().getAmountMinor(),
                  preparation.authorization().getCurrency(),
                  preparation.operation().getIdempotencyKey()));
    } catch (RuntimeException exception) {
      result = AuthorizationResult.unknown(null);
    }
    var outcome =
        persist(attemptId, preparation.authorization().getId(), preparation.operation().getId(),
            result);
    if (outcome.result().authorized() && preparation.previousAuthorizationId() != null) {
      // Keep the previous authorization until the replacement is confirmed, then release it.
      release(attemptId, preparation.previousAuthorizationId());
    }
    return outcome;
  }

  /** Reconciles an ambiguous authorization against current provider state. */
  public DepositOutcome reconcile(UUID attemptId, UUID authorizationId) {
    var authorization = store.findAuthorization(authorizationId);
    if (authorization.isEmpty()) {
      throw new IllegalStateException("Authorization not found.");
    }
    var result = paymentPort.retrieveAuthorization(authorization.get().getProviderIntentId());
    return persist(attemptId, authorizationId, null, result);
  }

  public boolean release(UUID attemptId, UUID authorizationId) {
    var authorization = store.findAuthorization(authorizationId).orElse(null);
    if (authorization == null) {
      return true;
    }
    if (!authorization.getStatus().open()) {
      return authorization.getStatus() == AuthorizationStatus.RELEASED
          || authorization.getStatus() == AuthorizationStatus.EXPIRED;
    }
    final ReleaseResult release = releaseProvider(authorization.getProviderIntentId());
    transactions.writeVoid(
        () -> {
          var current = store.findAuthorization(authorizationId).orElseThrow();
          if (release.released()) {
            current.markReleased(clock.instant());
            store.saveAuthorization(current);
          }
          recordReleaseOperation(attemptId, current, release);
          var attempt = attempts.lock(attemptId);
          if (attempt.getState() == PaymentAttemptState.COMPENSATION_PENDING
              || attempt.getState() == PaymentAttemptState.CANCELLATION_PENDING) {
            if (release.released()) {
              attempt.transitionTo(PaymentAttemptState.COMPENSATED, clock.instant());
            } else {
              attempt.transitionTo(PaymentAttemptState.RECONCILIATION_REQUIRED, clock.instant());
            }
            store.saveAttempt(attempt);
          }
        });
    return release.released();
  }

  private ReleaseResult releaseProvider(String providerIntentId) {
    try {
      return paymentPort.releaseAuthorization(providerIntentId);
    } catch (RuntimeException exception) {
      return new ReleaseResult(false, true, "unknown");
    }
  }

  /** Releases every still-open generation for a reservation. */
  public void releaseForBooking(UUID bookingId) {
    for (var authorization : store.authorizationsForBooking(bookingId)) {
      release(authorization.getAttemptId(), authorization.getId());
    }
  }

  private Preparation prepare(UUID attemptId) {
    return transactions.write(
        () -> {
          var attempt = attempts.lock(attemptId);
          var current = store.currentAuthorizationForAttempt(attemptId).orElse(null);

          if (attempt.getState() == PaymentAttemptState.CREATED) {
            attempt.transitionTo(PaymentAttemptState.AUTHORIZATION_PENDING, clock.instant());
          } else if (attempt.getState() != PaymentAttemptState.AUTHORIZATION_PENDING) {
            throw new IllegalStateException(
                "Cannot start a new authorization from " + attempt.getState() + ".");
          }

          var generation = current == null ? 1 : current.getGeneration() + 1;
          var now = clock.instant();
          var authorization =
              current != null && current.getStatus() == AuthorizationStatus.PENDING
                  ? current
                  : new AuthorizationEntity(
                      UUID.randomUUID(),
                      attemptId,
                      attempt.getUserId(),
                      attempt.getBookingId(),
                      attempt.getRideId(),
                      generation,
                       attempt.getDepositAmountMinor(),
                      properties.getCurrency(),
                      paymentPort.providerName(),
                      null,
                      "pending",
                      AuthorizationStatus.PENDING,
                      null,
                      now);
          final AuthorizationEntity savedAuthorization = store.saveAuthorization(authorization);

          var operationKey = attemptId + ":deposit:" + savedAuthorization.getGeneration();
          var operation =
              store
                  .findOperationByKey(operationKey)
                  .orElseGet(
                      () ->
                          store.saveOperation(
                              new PaymentOperationEntity(
                                  UUID.randomUUID(),
                                  attemptId,
                                  attempt.getBookingId(),
                                  attempt.getRideId(),
                                  PaymentOperationType.AUTHORIZE_DEPOSIT,
                                  savedAuthorization.getGeneration(),
                                   savedAuthorization.getAmountMinor(),
                                  properties.getCurrency(),
                                  operationKey,
                                  paymentPort.providerName(),
                                  now)));
          attempt.attachAuthorization(savedAuthorization.getId(), now);
          store.saveAttempt(attempt);
          return new Preparation(attempt, savedAuthorization, operation, null);
        });
  }

  private DepositOutcome persist(
      UUID attemptId, UUID authorizationId, UUID operationId, AuthorizationResult result) {
    return transactions.write(
        () -> {
          var now = clock.instant();
          var authorization = store.findAuthorization(authorizationId).orElseThrow();
          var status =
              result.authorized()
                  ? AuthorizationStatus.AUTHORIZED
                  : result.requiresCustomerAction()
                      ? AuthorizationStatus.REQUIRES_ACTION
                      : result.unknown()
                          ? AuthorizationStatus.UNKNOWN
                          : AuthorizationStatus.FAILED;
          authorization.recordProvider(
              result.providerIntentId(), result.providerStatus(), status,
              result.captureBefore(), now);
          authorization = store.saveAuthorization(authorization);
          if (operationId != null) {
            var operation = store.findOperation(operationId).orElse(null);
            if (operation != null) {
              operation.complete(
                  result.authorized()
                      ? PaymentOperationStatus.SUCCEEDED
                      : result.requiresCustomerAction()
                          ? PaymentOperationStatus.REQUIRES_ACTION
                          : result.unknown()
                              ? PaymentOperationStatus.UNKNOWN
                              : PaymentOperationStatus.FAILED,
                  result.providerStatus(),
                  result.failureCategory(),
                  now);
              store.saveOperation(operation);
            }
          }

          var attempt = attempts.lock(attemptId);
          var next =
              result.authorized()
                  ? PaymentAttemptState.AUTHORIZED
                  : result.requiresCustomerAction()
                      ? PaymentAttemptState.REQUIRES_CUSTOMER_ACTION
                      : result.unknown()
                          ? PaymentAttemptState.RECONCILIATION_REQUIRED
                          : PaymentAttemptState.DECLINED;
          if (attempt.getState() == PaymentAttemptState.AUTHORIZED
              && next != PaymentAttemptState.AUTHORIZED) {
            // Renewal failure must not move the attempt away from its valid authorization.
          } else if (attempt.getState() != next && attempt.getState().canTransitionTo(next)) {
            attempt.transitionTo(next, now);
          } else if (attempt.getState() == PaymentAttemptState.AUTHORIZED
              && next == PaymentAttemptState.AUTHORIZED) {
            // Idempotent resume.
          } else if (attempt.getState() == PaymentAttemptState.DECLINED
              && next == PaymentAttemptState.DECLINED) {
            // Idempotent replay.
          }
          attempt.recoveryInfo(
              result.unknown() ? "Ambiguous authorization; reconcile before retrying." : null);
          store.saveAttempt(attempt);
          return new DepositOutcome(authorization, result);
        });
  }

  private void recordReleaseOperation(
      UUID attemptId, AuthorizationEntity authorization, ReleaseResult release) {
    var key = attemptId + ":release:" + authorization.getGeneration();
    var operation =
        store
            .findOperationByKey(key)
            .orElseGet(
                () ->
                    store.saveOperation(
                        new PaymentOperationEntity(
                            UUID.randomUUID(),
                            attemptId,
                            authorization.getBookingId(),
                            authorization.getRideId(),
                            PaymentOperationType.RELEASE_AUTHORIZATION,
                            authorization.getGeneration(),
                            authorization.getAmountMinor(),
                            authorization.getCurrency(),
                            key,
                            paymentPort.providerName(),
                            clock.instant())));
    operation.complete(
        release.released()
            ? PaymentOperationStatus.SUCCEEDED
            : release.unknown() ? PaymentOperationStatus.UNKNOWN : PaymentOperationStatus.FAILED,
        release.providerStatus(),
        release.unknown() ? "ambiguous" : null,
        clock.instant());
    store.saveOperation(operation);
  }

  public AuthorizationEntity currentAuthorization(UUID attemptId) {
    return store.currentAuthorizationForAttempt(attemptId).orElse(null);
  }

  public List<AuthorizationEntity> openAuthorizations(UUID bookingId) {
    return store.authorizationsForBooking(bookingId);
  }

  public Optional<AuthorizationEntity> authorizationForBooking(UUID bookingId) {
    return store.currentAuthorizationForBooking(bookingId);
  }

  public record DepositOutcome(AuthorizationEntity authorization, AuthorizationResult result) {}

  private record Preparation(
      PaymentAttemptEntity attempt,
      AuthorizationEntity authorization,
      PaymentOperationEntity operation,
      UUID previousAuthorizationId) {}
}
