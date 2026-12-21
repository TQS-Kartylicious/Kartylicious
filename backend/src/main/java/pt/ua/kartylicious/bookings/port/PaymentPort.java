package pt.ua.kartylicious.bookings.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Application boundary for payment operations. Implementations never receive PAN or CVV: card data
 * stays in the browser (Stripe.js) or is replaced by a synthetic token in the simulator.
 */
public interface PaymentPort {

  /** Stable provider identifier, {@code stripe} or {@code simulated}. */
  String providerName();

  /** Creates a SetupIntent (or its simulator equivalent) for the authenticated customer. */
  SetupSession createSetupSession(UUID userId);

  /**
   * Verifies the SetupIntent/customer/payment-method ownership and brand, then activates the
   * method for the user. Stale or foreign setup attempts must be ignored.
   */
  Optional<PaymentMethodSummary> completeSetup(UUID userId, String setupIntentId);

  Optional<PaymentMethodSummary> findPaymentMethod(UUID userId);

  boolean hasPaymentMethod(UUID userId);

  AuthorizationResult authorizeDeposit(AuthorizationRequest request);

  AuthorizationResult retrieveAuthorization(String providerIntentId);

  ReleaseResult releaseAuthorization(String providerIntentId);

  /** Captures part or all of an existing manual-capture authorization. */
  ChargeResult captureDeposit(String providerIntentId, long amountMinor, String idempotencyKey);

  /** Charges a fare outside the deposit authorization (overage or expired authorization). */
  ChargeResult chargeOffSession(OffSessionChargeRequest request);

  /** Verifies a webhook signature against the raw body and normalizes the event. */
  WebhookEvent parseWebhook(String payload, String signatureHeader);

  record SetupSession(
      String provider,
      String setupIntentId,
      String clientSecret,
      String publishableKey) {}

  record AuthorizationRequest(
      UUID attemptId,
      UUID userId,
      UUID bookingId,
      UUID rideId,
      int generation,
      long amountMinor,
      String currency,
      String idempotencyKey) {}

  record AuthorizationResult(
      boolean authorized,
      boolean requiresCustomerAction,
      boolean unknown,
      String providerIntentId,
      String providerStatus,
      Instant captureBefore,
      String clientSecret,
      long amountReceivedMinor,
      String failureCategory) {

    public static AuthorizationResult authorized(
        String providerIntentId, String providerStatus, Instant captureBefore) {
      return new AuthorizationResult(
          true, false, false, providerIntentId, providerStatus, captureBefore, null, 0, null);
    }

    public static AuthorizationResult requiresAction(
        String providerIntentId, String status, String clientSecret) {
      return new AuthorizationResult(
          false, true, false, providerIntentId, status, null, clientSecret, 0,
          "requires_customer_action");
    }

    public static AuthorizationResult declined(String providerIntentId, String status) {
      return new AuthorizationResult(
          false, false, false, providerIntentId, status, null, null, 0, "declined");
    }

    public static AuthorizationResult unknown(String providerIntentId) {
      return new AuthorizationResult(
          false, false, true, providerIntentId, "unknown", null, null, 0, "ambiguous");
    }

    public static AuthorizationResult captured(String providerIntentId, long amountReceivedMinor) {
      return new AuthorizationResult(
          false, false, false, providerIntentId, "succeeded", null, null,
          amountReceivedMinor, null);
    }
  }

  record ReleaseResult(boolean released, boolean unknown, String providerStatus) {}

  record ChargeResult(
      boolean succeeded,
      boolean requiresCustomerAction,
      boolean unknown,
      long capturedMinor,
      String providerObjectId,
      String providerStatus,
      String clientSecret,
      String failureCategory) {

    public static ChargeResult succeeded(long capturedMinor, String objectId, String status) {
      return new ChargeResult(true, false, false, capturedMinor, objectId, status, null, null);
    }

    public static ChargeResult failed(String objectId, String status, String category) {
      return new ChargeResult(false, false, false, 0, objectId, status, null, category);
    }

    public static ChargeResult requiresAction(String objectId, String status, String clientSecret) {
      return new ChargeResult(
          false, true, false, 0, objectId, status, clientSecret, "requires_customer_action");
    }

    public static ChargeResult unknown(String objectId) {
      return new ChargeResult(false, false, true, 0, objectId, "unknown", null, "ambiguous");
    }
  }

  record OffSessionChargeRequest(
      UUID userId,
      UUID rideId,
      long amountMinor,
      String currency,
      String idempotencyKey,
      String description) {}

  record WebhookEvent(
      String id,
      String type,
      String providerObjectId,
      String providerStatus,
      UUID attemptId,
      UUID bookingId,
      UUID rideId,
      boolean succeeded,
      long amountReceivedMinor) {

    public Map<String, String> metadata() {
      return Map.of(
          "attemptId", String.valueOf(attemptId),
          "bookingId", String.valueOf(bookingId),
          "rideId", String.valueOf(rideId));
    }
  }

  /** Convenience for callers that only need an amount in euros. */
  static long toMinorUnits(BigDecimal amount) {
    return amount.movePointRight(2).longValueExact();
  }
}
