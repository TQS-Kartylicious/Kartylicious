package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentPort.AuthorizationResult;
import pt.ua.kartylicious.bookings.port.PaymentPort.ChargeResult;
import pt.ua.kartylicious.bookings.port.PaymentPort.OffSessionChargeRequest;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentOperationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentStore;
import pt.ua.kartylicious.payments.persistence.SettlementEntity;

/**
 * Settles a completed ride against the fare: capture at most the €20 deposit and charge any
 * overage separately. Settlement never blocks the physical return of the kart.
 */
@Service
public class SettlementService {
  private final PaymentPort paymentPort;
  private final PaymentStore store;
  private final DepositAuthorizationService deposits;
  private final PaymentTransactionRunner transactions;
  private final Clock clock;
  private final PaymentProperties properties;

  public SettlementService(
      PaymentPort paymentPort,
      PaymentStore store,
      DepositAuthorizationService deposits,
      PaymentTransactionRunner transactions,
      Clock clock,
      PaymentProperties properties) {
    this.paymentPort = paymentPort;
    this.store = store;
    this.deposits = deposits;
    this.transactions = transactions;
    this.clock = clock;
    this.properties = properties;
  }

  public SettlementOutcome settle(
      UUID rideId, UUID userId, UUID paymentReferenceId, long fareMinor) {
    var settlement =
        transactions.write(
            () ->
                store
                    .findSettlement(rideId)
                    .orElseGet(
                        () ->
                            store.saveSettlement(
                                new SettlementEntity(
                                    rideId,
                                    userId,
                                    resolveAuthorization(rideId, paymentReferenceId).map(AuthorizationEntity::getId)
                                        .orElse(null),
                                    fareMinor,
                                    properties.getCurrency(),
                                    clock.instant()))));
    if (settlement.getStatus() == SettlementStatus.SETTLED) {
      return new SettlementOutcome(settlement, true, "Payment settled.", null);
    }
    var authorization = resolveAuthorization(rideId, paymentReferenceId).orElse(null);
    if (fareMinor <= 0) {
      var released =
          authorization == null
              || deposits.release(authorization.getAttemptId(), authorization.getId());
      var settledWithoutCharge =
          transactions.write(
              () -> {
                var current = store.findSettlement(rideId).orElseThrow();
                current.refreshStatus(clock.instant());
                if (released && authorization != null) {
                  current.recordReleased(authorization.getAmountMinor(), clock.instant());
                } else if (!released) {
                  current.recordFailure(
                      SettlementStatus.PENDING, "deposit_release_pending", clock.instant());
                }
                return store.saveSettlement(current);
              });
      return new SettlementOutcome(
          settledWithoutCharge,
          released,
          released ? "No fare is due; your deposit was released." : "Deposit release is pending.",
          null);
    }

    if (authorization == null) {
      settlement = markFailure(rideId, SettlementStatus.FAILED, "no_authorization");
      return new SettlementOutcome(
          settlement, false, "Payment pending: no authorization was found.", null);
    }

    var now = clock.instant();
    var expired =
        authorization.getCaptureBefore() != null && !authorization.getCaptureBefore().isAfter(now);
    if (expired || authorization.getStatus() != AuthorizationStatus.AUTHORIZED) {
      return recoverWithFullFare(rideId, settlement, authorization, fareMinor, now);
    }

    long depositCapture = Math.min(fareMinor, authorization.getAmountMinor());
    long overage = Math.max(0, fareMinor - depositCapture);

    if (settlement.getDepositCapturedMinor() == 0) {
      var capture = captureDeposit(rideId, authorization, depositCapture, now);
      if (capture.requiresCustomerAction()) {
        settlement = markFailure(rideId, SettlementStatus.REQUIRES_ACTION, "sca_required");
        return new SettlementOutcome(
            settlement, false, "Payment needs authentication before it can settle.",
            capture.clientSecret());
      }
      if (capture.unknown()) {
        settlement = markFailure(rideId, SettlementStatus.PENDING, "reconciliation_required");
        return new SettlementOutcome(
            settlement, false, "Payment is pending provider confirmation.", null);
      }
      if (!capture.succeeded()) {
        settlement = markFailure(rideId, SettlementStatus.PENDING, capture.failureCategory());
        return new SettlementOutcome(
            settlement, false, "Payment pending: the deposit capture was declined.", null);
      }
      var captured = capture.capturedMinor();
      long released = Math.max(0, authorization.getAmountMinor() - captured);
      settlement =
          transactions.write(
              () -> {
                var current = store.findSettlement(rideId).orElseThrow();
                current.recordDepositCapture(captured, capture.providerStatus(), clock.instant());
                current.recordReleased(released, clock.instant());
                return store.saveSettlement(current);
              });
      if (overage == 0) {
        return new SettlementOutcome(
            settlement, settlement.getStatus() == SettlementStatus.SETTLED,
            settlement.getStatus() == SettlementStatus.SETTLED
                ? "Payment settled."
                : "Payment partially settled.",
            null);
      }
    }

    if (settlement.getAdditionalChargeMinor() == 0
        && settlement.getPaidMinor() < fareMinor) {
      long remaining = fareMinor - settlement.getPaidMinor();
      var charge =
          chargeOffSession(
              rideId,
              userId,
              remaining,
              now,
              PaymentOperationType.ADDITIONAL_CHARGE,
              "ride:" + rideId + ":additional:" + remaining);
      if (charge.requiresCustomerAction()) {
        settlement = markFailure(rideId, SettlementStatus.REQUIRES_ACTION, "sca_required");
        return new SettlementOutcome(
            settlement, false, "Additional payment needs authentication.",
            charge.clientSecret());
      }
      if (charge.unknown()) {
        settlement = markFailure(rideId, SettlementStatus.PENDING, "reconciliation_required");
        return new SettlementOutcome(
            settlement, false, "Additional payment is pending provider confirmation.", null);
      }
      if (!charge.succeeded()) {
        settlement = markFailure(rideId, SettlementStatus.PARTIALLY_PAID, charge.failureCategory());
        return new SettlementOutcome(
            settlement, false, "Ride completed. The remaining fare is still pending.", null);
      }
      settlement =
          transactions.write(
              () -> {
                var current = store.findSettlement(rideId).orElseThrow();
                current.recordAdditionalCharge(
                    charge.capturedMinor(), charge.providerStatus(), clock.instant());
                return store.saveSettlement(current);
              });
    }

    var settled = settlement.getStatus() == SettlementStatus.SETTLED;
    return new SettlementOutcome(
        settlement,
        settled,
        settled ? "Payment settled." : "Ride completed. The remaining fare is pending.",
        null);
  }

  private SettlementOutcome recoverWithFullFare(
      UUID rideId,
      SettlementEntity settlement,
      AuthorizationEntity authorization,
      long fareMinor,
      java.time.Instant now) {
    // Reconcile first: a crashed process may already have captured (part of) the fare.
    var current = paymentPort.retrieveAuthorization(authorization.getProviderIntentId());
    if (current.unknown()) {
      var pending = markFailure(rideId, SettlementStatus.PENDING, "reconciliation_required");
      return new SettlementOutcome(
          pending, false, "Payment is pending provider confirmation.", null);
    }
    if (current.amountReceivedMinor() > 0) {
      var updated =
          transactions.write(
              () -> {
                var existing = store.findSettlement(rideId).orElseThrow();
                existing.recordDepositCapture(
                    current.amountReceivedMinor(), current.providerStatus(), clock.instant());
                return store.saveSettlement(existing);
              });
      var remaining = fareMinor - updated.getPaidMinor();
      if (remaining <= 0) {
        return new SettlementOutcome(updated, true, "Payment settled.", null);
      }
      return chargeRemaining(rideId, updated.getUserId(), updated, remaining);
    }

    return chargeFullFare(rideId, settlement.getUserId(), settlement, fareMinor);
  }

  private SettlementOutcome chargeFullFare(
      UUID rideId, UUID userId, SettlementEntity settlement, long fareMinor) {
    var charge =
        chargeOffSession(
            rideId,
            userId,
            fareMinor,
            clock.instant(),
            PaymentOperationType.FULL_FARE_RECOVERY_CHARGE,
            "ride:" + rideId + ":full-fare:" + fareMinor);
    if (charge.requiresCustomerAction()) {
      var updated = markFailure(rideId, SettlementStatus.REQUIRES_ACTION, "sca_required");
      return new SettlementOutcome(
          updated, false, "Payment needs authentication.", charge.clientSecret());
    }
    if (charge.unknown()) {
      var updated = markFailure(rideId, SettlementStatus.PENDING, "reconciliation_required");
      return new SettlementOutcome(
          updated, false, "Payment is pending provider confirmation.", null);
    }
    if (!charge.succeeded()) {
      var updated = markFailure(rideId, SettlementStatus.FAILED, charge.failureCategory());
      return new SettlementOutcome(
          updated, false, "Ride completed. The fare is still pending payment.", null);
    }
    var updated =
        transactions.write(
            () -> {
              var current = store.findSettlement(rideId).orElseThrow();
              current.recordAdditionalCharge(
                  charge.capturedMinor(), charge.providerStatus(), clock.instant());
              return store.saveSettlement(current);
            });
    return new SettlementOutcome(
        updated,
        updated.getStatus() == SettlementStatus.SETTLED,
        updated.getStatus() == SettlementStatus.SETTLED
            ? "Payment settled."
            : "Ride completed. The fare is still pending payment.",
        null);
  }

  private SettlementOutcome chargeRemaining(
      UUID rideId, UUID userId, SettlementEntity settlement, long remaining) {
    var charge =
        chargeOffSession(
            rideId,
            userId,
            remaining,
            clock.instant(),
            PaymentOperationType.ADDITIONAL_CHARGE,
            "ride:" + rideId + ":additional:" + remaining);
    if (charge.requiresCustomerAction()) {
      var updated = markFailure(rideId, SettlementStatus.REQUIRES_ACTION, "sca_required");
      return new SettlementOutcome(
          updated, false, "Payment needs authentication.", charge.clientSecret());
    }
    if (charge.unknown()) {
      var updated = markFailure(rideId, SettlementStatus.PENDING, "reconciliation_required");
      return new SettlementOutcome(
          updated, false, "Payment is pending provider confirmation.", null);
    }
    if (!charge.succeeded()) {
      var updated = markFailure(rideId, SettlementStatus.PARTIALLY_PAID, charge.failureCategory());
      return new SettlementOutcome(
          updated, false, "Ride completed. The remaining fare is still pending.", null);
    }
    var updated =
        transactions.write(
            () -> {
              var current = store.findSettlement(rideId).orElseThrow();
              current.recordAdditionalCharge(
                  charge.capturedMinor(), charge.providerStatus(), clock.instant());
              return store.saveSettlement(current);
            });
    return new SettlementOutcome(
        updated,
        updated.getStatus() == SettlementStatus.SETTLED,
        updated.getStatus() == SettlementStatus.SETTLED
            ? "Payment settled."
            : "Ride completed. The remaining fare is still pending.",
        null);
  }

  private ChargeResult captureDeposit(
      UUID rideId, AuthorizationEntity authorization, long amountMinor, java.time.Instant now) {
    var key = "ride:" + rideId + ":deposit-capture";
    var operation = operation(rideId, authorization, PaymentOperationType.CAPTURE_DEPOSIT,
        amountMinor, key, now);
    ChargeResult result;
    try {
      result = paymentPort.captureDeposit(authorization.getProviderIntentId(), amountMinor, key);
    } catch (RuntimeException exception) {
      result = ChargeResult.unknown(authorization.getProviderIntentId());
    }
    complete(operation.getId(), result.providerObjectId(), result.succeeded(),
        result.requiresCustomerAction(), result.unknown(), result.failureCategory());
    if (result.succeeded()) {
      authorization.markCaptured(clock.instant());
      store.saveAuthorization(authorization);
    }
    return result;
  }

  private ChargeResult chargeOffSession(
      UUID rideId,
      UUID userId,
      long amountMinor,
      java.time.Instant now,
      PaymentOperationType type,
      String key) {
    var operation = operation(rideId, null, type, amountMinor, key, now);
    ChargeResult result;
    try {
      result =
          paymentPort.chargeOffSession(
              new OffSessionChargeRequest(
                  userId,
                  rideId,
                  amountMinor,
                  properties.getCurrency(),
                  key,
                  "Kartylicious ride fare " + rideId));
    } catch (RuntimeException exception) {
      result = ChargeResult.unknown(null);
    }
    complete(operation.getId(), result.providerObjectId(), result.succeeded(),
        result.requiresCustomerAction(), result.unknown(), result.failureCategory());
    return result;
  }

  private PaymentOperationEntity operation(
      UUID rideId,
      AuthorizationEntity authorization,
      PaymentOperationType type,
      long amountMinor,
      String key,
      java.time.Instant now) {
    return transactions.write(
        () ->
            store
                .findOperationByKey(key)
                .orElseGet(
                    () ->
                        store.saveOperation(
                            new PaymentOperationEntity(
                                UUID.randomUUID(),
                                authorization == null ? null : authorization.getAttemptId(),
                                authorization == null ? null : authorization.getBookingId(),
                                rideId,
                                type,
                                authorization == null ? 1 : authorization.getGeneration(),
                                amountMinor,
                                properties.getCurrency(),
                                key,
                                paymentPort.providerName(),
                                now))));
  }

  private void complete(
      UUID operationId,
      String providerObjectId,
      boolean succeeded,
      boolean requiresAction,
      boolean unknown,
      String failureCategory) {
    transactions.writeVoid(
        () -> {
          var operation = store.findOperation(operationId).orElse(null);
          if (operation == null) {
            return;
          }
          operation.recordProviderObject(providerObjectId, clock.instant());
          operation.complete(
              succeeded
                  ? PaymentOperationStatus.SUCCEEDED
                  : requiresAction
                      ? PaymentOperationStatus.REQUIRES_ACTION
                      : unknown
                          ? PaymentOperationStatus.UNKNOWN
                          : PaymentOperationStatus.FAILED,
              succeeded ? "succeeded" : requiresAction ? "requires_action" : unknown ? "unknown"
                  : "failed",
              failureCategory,
              clock.instant());
          store.saveOperation(operation);
        });
  }

  private Optional<AuthorizationEntity> resolveAuthorization(
      UUID rideId, UUID paymentReferenceId) {
    var byRide = store.currentAuthorizationForRide(rideId);
    if (byRide.isPresent()) {
      return byRide;
    }
    var settlement = store.findSettlement(rideId).orElse(null);
    if (settlement != null && settlement.getAuthorizationId() != null) {
      var byId = store.findAuthorization(settlement.getAuthorizationId());
      if (byId.isPresent()) {
        return byId;
      }
    }
    if (paymentReferenceId != null) {
      var byBooking = store.currentAuthorizationForBooking(paymentReferenceId);
      if (byBooking.isPresent()) {
        return byBooking;
      }
      return store.findAuthorization(paymentReferenceId);
    }
    return Optional.empty();
  }

  private SettlementEntity markFailure(
      UUID rideId, SettlementStatus status, String category) {
    return transactions.write(
        () -> {
          var settlement = store.findSettlement(rideId).orElseThrow();
          settlement.recordFailure(status, category, clock.instant());
          return store.saveSettlement(settlement);
        });
  }

  public Optional<SettlementEntity> find(UUID rideId) {
    return store.findSettlement(rideId);
  }

  public SettlementEntity recordReservationAuthorization(
      UUID rideId, UUID userId, UUID bookingId, long fareMinor) {
    var authorization = store.currentAuthorizationForBooking(bookingId).orElse(null);
    return transactions.write(
        () ->
            store
                .findSettlement(rideId)
                .orElseGet(
                    () ->
                        store.saveSettlement(
                            new SettlementEntity(
                                rideId,
                                userId,
                                authorization == null ? null : authorization.getId(),
                                fareMinor,
                                properties.getCurrency(),
                                clock.instant()))));
  }

  public record SettlementOutcome(
      SettlementEntity settlement, boolean settled, String message, String clientSecret) {}
}
