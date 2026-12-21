package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentPort.WebhookEvent;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentStore;

/** Applies verified Stripe webhook events idempotently and without moving local state backwards. */
@Service
public class PaymentWebhookService {
  private static final Logger LOGGER = LoggerFactory.getLogger(PaymentWebhookService.class);

  private final PaymentPort paymentPort;
  private final PaymentStore store;
  private final PaymentTransactionRunner transactions;
  private final Clock clock;

  public PaymentWebhookService(
      PaymentPort paymentPort,
      PaymentStore store,
      PaymentTransactionRunner transactions,
      Clock clock) {
    this.paymentPort = paymentPort;
    this.store = store;
    this.transactions = transactions;
    this.clock = clock;
  }

  public WebhookEvent verify(String payload, String signature) {
    return paymentPort.parseWebhook(payload, signature);
  }

  /** Returns {@code false} when the event must be retried by Stripe. */
  public boolean handle(WebhookEvent event) {
    if (!store.recordWebhookEvent(
        event.id(), event.type(), event.providerObjectId(), clock.instant())) {
      LOGGER.debug("Skipping duplicate Stripe event {}", event.id());
      return true;
    }
    try {
      var outcome = reconcile(event);
      store.completeWebhookEvent(event.id(), outcome, clock.instant());
      return true;
    } catch (RuntimeException exception) {
      LOGGER.warn("Stripe event {} could not be reconciled yet", event.id(), exception);
      store.completeWebhookEvent(event.id(), "RETRY_REQUIRED", clock.instant());
      return false;
    }
  }

  private String reconcile(WebhookEvent event) {
    if (!event.type().startsWith("payment_intent.")) {
      return "IGNORED";
    }
    return transactions.write(
        () -> {
          var authorization =
              store
                  .findAuthorizationByProviderIntent(
                      paymentPort.providerName(), event.providerObjectId())
                  .orElse(null);
          if (authorization == null) {
            if (event.attemptId() != null) {
              store
                  .findAttempt(event.attemptId())
                  .ifPresent(
                      attempt -> {
                        attempt.recoveryInfo(
                            "Provider event "
                                + event.type()
                                + " for "
                                + event.providerObjectId());
                        store.saveAttempt(attempt);
                      });
            }
            return "NO_LOCAL_AUTHORIZATION";
          }
          var now = clock.instant();
          var state =
              switch (event.type()) {
                case "payment_intent.amount_capturable_updated",
                    "payment_intent.requires_capture" -> AuthorizationStatus.AUTHORIZED;
                case "payment_intent.succeeded" -> AuthorizationStatus.CAPTURED;
                case "payment_intent.canceled" -> AuthorizationStatus.RELEASED;
                case "payment_intent.payment_failed" -> AuthorizationStatus.FAILED;
                case "payment_intent.processing" -> AuthorizationStatus.UNKNOWN;
                default -> authorization.getStatus();
              };
          // Never move a captured/released authorization backwards.
          if (authorization.getStatus() == AuthorizationStatus.CAPTURED
              || authorization.getStatus() == AuthorizationStatus.RELEASED) {
            return "IGNORED_STALE";
          }
          authorization.updateProvider(
              event.providerStatus(), state, authorization.getCaptureBefore(), now);
          store.saveAuthorization(authorization);
          return "PROCESSED";
        });
  }

  public static UUID parseUuid(String value) {
    if (value == null || value.isBlank() || "null".equals(value)) {
      return null;
    }
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }
}
