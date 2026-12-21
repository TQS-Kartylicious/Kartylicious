package pt.ua.kartylicious.bookings.persistence;

import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Charge;
import com.stripe.model.Customer;
import com.stripe.model.Event;
import com.stripe.model.PaymentIntent;
import com.stripe.model.PaymentMethod;
import com.stripe.model.SetupIntent;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.PaymentIntentCaptureParams;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.PaymentIntentRetrieveParams;
import com.stripe.param.SetupIntentCreateParams;
import com.stripe.param.SetupIntentRetrieveParams;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import pt.ua.kartylicious.bookings.PaymentMethodValidationException;
import pt.ua.kartylicious.bookings.PaymentProviderSetupException;
import pt.ua.kartylicious.bookings.port.PaymentMethodSummary;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.payments.DepositAmount;
import pt.ua.kartylicious.payments.PaymentProperties;
import pt.ua.kartylicious.payments.persistence.PaymentCustomerEntity;
import pt.ua.kartylicious.payments.persistence.PaymentInstrumentEntity;
import pt.ua.kartylicious.payments.persistence.PaymentStore;

/** Stripe test-mode adapter. Live-mode keys are rejected on startup. */
@Repository
@ConditionalOnProperty(name = "payment.provider", havingValue = "stripe")
public class StripePaymentAdapter implements PaymentPort {
  private static final Logger LOGGER = LoggerFactory.getLogger(StripePaymentAdapter.class);
  private final PaymentStore store;
  private final PaymentProperties properties;
  private final Clock clock;
  private final RequestOptions requestOptions;

  public StripePaymentAdapter(PaymentStore store, PaymentProperties properties, Clock clock) {
    this.store = store;
    this.properties = properties;
    this.clock = clock;

    var secret = properties.getStripe().getSecretKey();
    if (secret == null || secret.isBlank()) {
      throw new IllegalStateException(
          "STRIPE_SECRET_KEY is required when PAYMENT_PROVIDER=stripe.");
    }
    if (!secret.startsWith("sk_test_") && !secret.startsWith("rk_test_")) {
      throw new IllegalStateException(
          "STRIPE_SECRET_KEY must be a Stripe test-mode key starting with sk_test_ or rk_test_.");
    }
    var publishable = properties.getStripe().getPublishableKey();
    if (publishable == null || publishable.isBlank()) {
      throw new IllegalStateException(
          "STRIPE_PUBLISHABLE_KEY is required when PAYMENT_PROVIDER=stripe.");
    }
    if (!publishable.startsWith("pk_test_")) {
      throw new IllegalStateException(
          "STRIPE_PUBLISHABLE_KEY must be a Stripe test-mode key starting with pk_test_.");
    }
    var webhookSecret = properties.getStripe().getWebhookSecret();
    if ((webhookSecret == null || webhookSecret.isBlank())
        && properties.isStripeWebhookSecretRequired()) {
      throw new IllegalStateException(
          "STRIPE_WEBHOOK_SECRET is required when PAYMENT_PROVIDER=stripe.");
    }
    if (webhookSecret == null || webhookSecret.isBlank()) {
      LOGGER.warn(
          "Stripe webhook signature verification is disabled because no webhook secret is "
              + "configured.");
    }
    this.requestOptions = RequestOptions.builder().setApiKey(secret).build();
  }

  @Override
  public String providerName() {
    return "stripe";
  }

  @Override
  public SetupSession createSetupSession(UUID userId) {
    try {
      var customer = ensureCustomer(userId);
      var params =
          SetupIntentCreateParams.builder()
              .setCustomer(customer.getProviderCustomerId())
              .setUsage(SetupIntentCreateParams.Usage.OFF_SESSION)
              .addAllowedPaymentMethodType(
                  SetupIntentCreateParams.AllowedPaymentMethodType.CARD)
              .putMetadata("userId", userId.toString())
              .build();
      var setupIntent =
          SetupIntent.create(
              params,
              withIdempotency("setup-intent:" + userId + ":" + UUID.randomUUID()));
      return new SetupSession(
          providerName(),
          setupIntent.getId(),
          setupIntent.getClientSecret(),
          properties.getStripe().getPublishableKey());
    } catch (StripeException exception) {
      throw setupFailure("Stripe SetupIntent creation failed", exception);
    }
  }

  @Override
  public Optional<PaymentMethodSummary> completeSetup(UUID userId, String setupIntentId) {
    try {
      var customer = ensureCustomer(userId);
      var setupIntent =
          SetupIntent.retrieve(
              setupIntentId,
              SetupIntentRetrieveParams.builder().addExpand("payment_method").build(),
              requestOptions);
      if (!"succeeded".equals(setupIntent.getStatus())
          || !customer.getProviderCustomerId().equals(setupIntent.getCustomer())
          || setupIntent.getPaymentMethod() == null) {
        throw new PaymentMethodValidationException();
      }

      var paymentMethod = PaymentMethod.retrieve(setupIntent.getPaymentMethod(), requestOptions);
      if (!customer.getProviderCustomerId().equals(paymentMethod.getCustomer())
          || paymentMethod.getCard() == null) {
        throw new PaymentMethodValidationException();
      }
      var brand = normalizeBrand(paymentMethod.getCard().getBrand());
      var card = paymentMethod.getCard();
      if (card.getExpMonth() == null
          || card.getExpYear() == null
          || card.getLast4() == null) {
        throw new PaymentMethodValidationException();
      }

      if (store.findActiveInstrument(userId).isPresent()) {
        var active = store.findActiveInstrument(userId).orElseThrow();
        var setupCreated = Instant.ofEpochSecond(setupIntent.getCreated());
        if (active.getCreatedAt().isAfter(setupCreated)) {
          // A newer setup already became active; do not let a stale completion overwrite it.
          return Optional.of(summary(active));
        }
        if (active.getProviderMethodId().equals(paymentMethod.getId())) {
          return Optional.of(summary(active));
        }
      }

      var now = clock.instant();
      store.lockCustomer(userId);
      var instrument =
          store
              .findInstrumentByProviderMethod(providerName(), paymentMethod.getId())
              .orElseGet(
                  () ->
                      new PaymentInstrumentEntity(
                          UUID.randomUUID(),
                          userId,
                          providerName(),
                          paymentMethod.getId(),
                          brand,
                          card.getLast4(),
                          card.getExpMonth().intValue(),
                          card.getExpYear().intValue(),
                          now));
      if (instrument.getStatus() != PaymentInstrumentEntity.Status.ACTIVE) {
        instrument.reactivate(now);
      }
      store.saveInstrument(instrument);
      store.supersedeInstruments(userId, instrument.getId(), now);
      return Optional.of(
          new PaymentMethodSummary(
              providerName(),
              brand,
              instrument.getLastFour(),
              instrument.getExpirationMonth(),
              instrument.getExpirationYear()));
    } catch (StripeException exception) {
      LOGGER.warn("Stripe SetupIntent verification failed: {}", exception.getCode());
      throw new PaymentMethodValidationException();
    }
  }

  @Override
  public Optional<PaymentMethodSummary> findPaymentMethod(UUID userId) {
    return store
        .findActiveInstrument(userId)
        .filter(instrument -> providerName().equals(instrument.getProvider()))
        .map(this::summary);
  }

  @Override
  public boolean hasPaymentMethod(UUID userId) {
    return userId != null && findPaymentMethod(userId).isPresent();
  }

  @Override
  public AuthorizationResult authorizeDeposit(AuthorizationRequest request) {
    var instrument = store.findActiveInstrument(request.userId());
    var customer = store.findCustomer(request.userId());
    if (instrument.isEmpty() || customer.isEmpty()) {
      return AuthorizationResult.declined(null, "no_payment_method");
    }
    try {
      var params =
          PaymentIntentCreateParams.builder()
              .setAmount(request.amountMinor())
              .setCurrency(request.currency())
              .setCustomer(customer.get().getProviderCustomerId())
              .setPaymentMethod(instrument.get().getProviderMethodId())
              .setCaptureMethod(PaymentIntentCreateParams.CaptureMethod.MANUAL)
              .setConfirm(true)
              .setOffSession(false)
              .setPaymentMethodOptions(
                  PaymentIntentCreateParams.PaymentMethodOptions.builder()
                      .setCard(
                          PaymentIntentCreateParams.PaymentMethodOptions.Card.builder()
                              .setRequestExtendedAuthorization(
                                  PaymentIntentCreateParams.PaymentMethodOptions.Card
                                      .RequestExtendedAuthorization.IF_AVAILABLE)
                              .build())
                      .build())
              .putMetadata("attemptId", request.attemptId().toString())
              .putMetadata("bookingId", String.valueOf(request.bookingId()))
              .putMetadata("rideId", String.valueOf(request.rideId()))
              .putMetadata("generation", String.valueOf(request.generation()))
              .addExpand("latest_charge")
              .build();
      var intent =
          PaymentIntent.create(params, withIdempotency(request.idempotencyKey()));
      return toAuthorizationResult(intent);
    } catch (StripeException exception) {
      return fromStripeFailure(exception);
    }
  }

  @Override
  public AuthorizationResult retrieveAuthorization(String providerIntentId) {
    if (providerIntentId == null || providerIntentId.isBlank()) {
      return AuthorizationResult.unknown(null);
    }
    try {
      var intent =
          PaymentIntent.retrieve(
              providerIntentId,
              PaymentIntentRetrieveParams.builder().addExpand("latest_charge").build(),
              requestOptions);
      return toAuthorizationResult(intent);
    } catch (StripeException exception) {
      return fromStripeFailure(exception);
    }
  }

  @Override
  public ReleaseResult releaseAuthorization(String providerIntentId) {
    try {
      var intent = PaymentIntent.retrieve(providerIntentId, requestOptions);
      if ("canceled".equals(intent.getStatus())) {
        return new ReleaseResult(true, false, "canceled");
      }
      if ("succeeded".equals(intent.getStatus())) {
        return new ReleaseResult(false, false, "already_captured");
      }
      var canceled = intent.cancel(requestOptions);
      return new ReleaseResult(true, false, canceled.getStatus());
    } catch (StripeException exception) {
      if (exception.getCode() != null && exception.getCode().contains("already")) {
        return new ReleaseResult(true, false, exception.getCode());
      }
      return new ReleaseResult(false, true, "unknown");
    }
  }

  @Override
  public ChargeResult captureDeposit(
      String providerIntentId, long amountMinor, String idempotencyKey) {
    try {
      var intent = PaymentIntent.retrieve(providerIntentId, requestOptions);
      if ("succeeded".equals(intent.getStatus())) {
        var received = intent.getAmountReceived() == null ? 0 : intent.getAmountReceived();
        return received == amountMinor
            ? ChargeResult.succeeded(received, intent.getId(), intent.getStatus())
            : ChargeResult.failed(intent.getId(), intent.getStatus(), "already_captured");
      }
      var captured =
          intent.capture(
              PaymentIntentCaptureParams.builder().setAmountToCapture(amountMinor).build(),
              withIdempotency(idempotencyKey));
      if ("succeeded".equals(captured.getStatus())
          && captured.getAmountReceived() != null
          && captured.getAmountReceived() == amountMinor
          && properties.getCurrency().equalsIgnoreCase(captured.getCurrency())) {
        return ChargeResult.succeeded(
            captured.getAmountReceived(), captured.getId(), captured.getStatus());
      }
      return chargeResult(captured);
    } catch (StripeException exception) {
      return fromStripeChargeFailure(exception, providerIntentId);
    }
  }

  @Override
  public ChargeResult chargeOffSession(OffSessionChargeRequest request) {
    var instrument = store.findActiveInstrument(request.userId());
    var customer = store.findCustomer(request.userId());
    if (instrument.isEmpty() || customer.isEmpty()) {
      return ChargeResult.failed(null, "no_payment_method", "no_payment_method");
    }
    try {
      var params =
          PaymentIntentCreateParams.builder()
              .setAmount(request.amountMinor())
              .setCurrency(request.currency())
              .setCustomer(customer.get().getProviderCustomerId())
              .setPaymentMethod(instrument.get().getProviderMethodId())
              .setCaptureMethod(PaymentIntentCreateParams.CaptureMethod.AUTOMATIC)
              .setConfirm(true)
              .setOffSession(true)
              .setDescription(request.description())
              .putMetadata("rideId", String.valueOf(request.rideId()))
              .putMetadata("userId", String.valueOf(request.userId()))
              .build();
      var intent =
          PaymentIntent.create(params, withIdempotency(request.idempotencyKey()));
      return chargeResult(intent);
    } catch (StripeException exception) {
      return fromStripeChargeFailure(exception, null);
    }
  }

  @Override
  public WebhookEvent parseWebhook(String payload, String signatureHeader) {
    var webhookSecret = properties.getStripe().getWebhookSecret();
    if (webhookSecret == null || webhookSecret.isBlank()) {
      throw new InvalidWebhookSignatureException();
    }
    try {
      var event =
          Webhook.constructEvent(
              payload, signatureHeader, webhookSecret);
      return toWebhookEvent(event);
    } catch (SignatureVerificationException exception) {
      throw new InvalidWebhookSignatureException();
    }
  }

  private WebhookEvent toWebhookEvent(Event event) {
    var object = event.getDataObjectDeserializer().getObject().orElse(null);
    if (object instanceof PaymentIntent intent) {
      return new WebhookEvent(
          event.getId(),
          event.getType(),
          intent.getId(),
          intent.getStatus(),
          uuid(intent.getMetadata().get("attemptId")),
          uuid(intent.getMetadata().get("bookingId")),
          uuid(intent.getMetadata().get("rideId")),
          "succeeded".equals(intent.getStatus()),
          intent.getAmountReceived() == null ? 0 : intent.getAmountReceived());
    }
    if (object instanceof SetupIntent setupIntent) {
      return new WebhookEvent(
          event.getId(),
          event.getType(),
          setupIntent.getId(),
          setupIntent.getStatus(),
          uuid(setupIntent.getMetadata().get("attemptId")),
          null,
          null,
          "succeeded".equals(setupIntent.getStatus()),
          0);
    }
    return new WebhookEvent(
        event.getId(), event.getType(), null, null, null, null, null, false, 0);
  }

  private AuthorizationResult toAuthorizationResult(PaymentIntent intent) throws StripeException {
    if ("requires_capture".equals(intent.getStatus())) {
      var amount = intent.getAmount() == null ? -1 : intent.getAmount();
      var currency = intent.getCurrency();
      if (amount < DepositAmount.MINIMUM_MINOR
          || !properties.getCurrency().equalsIgnoreCase(currency)) {
        return AuthorizationResult.unknown(intent.getId());
      }
      return AuthorizationResult.authorized(
          intent.getId(), intent.getStatus(), captureBefore(intent));
    }
    if ("succeeded".equals(intent.getStatus())) {
      return AuthorizationResult.captured(
          intent.getId(),
          intent.getAmountReceived() == null ? 0 : intent.getAmountReceived());
    }
    if ("requires_action".equals(intent.getStatus())
        || "requires_confirmation".equals(intent.getStatus())) {
      return AuthorizationResult.requiresAction(
          intent.getId(), intent.getStatus(), intent.getClientSecret());
    }
    if ("processing".equals(intent.getStatus())) {
      return AuthorizationResult.unknown(intent.getId());
    }
    return AuthorizationResult.declined(intent.getId(), intent.getStatus());
  }

  private ChargeResult chargeResult(PaymentIntent intent) {
    if ("succeeded".equals(intent.getStatus())
        && intent.getAmountReceived() != null
        && properties.getCurrency().equalsIgnoreCase(intent.getCurrency())) {
      return ChargeResult.succeeded(
          intent.getAmountReceived(), intent.getId(), intent.getStatus());
    }
    if ("requires_action".equals(intent.getStatus())) {
      return ChargeResult.requiresAction(
          intent.getId(), intent.getStatus(), intent.getClientSecret());
    }
    if ("processing".equals(intent.getStatus())) {
      return ChargeResult.unknown(intent.getId());
    }
    return ChargeResult.failed(intent.getId(), intent.getStatus(), "declined");
  }

  private AuthorizationResult fromStripeFailure(StripeException exception) {
    var code = exception.getCode() == null ? "unknown" : exception.getCode();
    if ("card_declined".equals(code)
        || "expired_card".equals(code)
        || "incorrect_cvc".equals(code)
        || "authentication_required".equals(code)) {
      return AuthorizationResult.declined(null, code);
    }
    return AuthorizationResult.unknown(null);
  }

  private ChargeResult fromStripeChargeFailure(StripeException exception, String objectId) {
    var code = exception.getCode() == null ? "unknown" : exception.getCode();
    if ("card_declined".equals(code) || "expired_card".equals(code)) {
      return ChargeResult.failed(objectId, code, code);
    }
    if ("authentication_required".equals(code)) {
      return ChargeResult.requiresAction(objectId, code, null);
    }
    return ChargeResult.unknown(objectId);
  }

  private Instant captureBefore(PaymentIntent intent) {
    var charge = intent.getLatestChargeObject();
    if (charge == null && intent.getLatestCharge() != null) {
      try {
        charge = Charge.retrieve(intent.getLatestCharge(), requestOptions);
      } catch (StripeException exception) {
        return null;
      }
    }
    if (charge == null
        || charge.getPaymentMethodDetails() == null
        || charge.getPaymentMethodDetails().getCard() == null
        || charge.getPaymentMethodDetails().getCard().getCaptureBefore() == null) {
      return null;
    }
    return Instant.ofEpochSecond(charge.getPaymentMethodDetails().getCard().getCaptureBefore());
  }

  private PaymentCustomerEntity ensureCustomer(UUID userId) {
    var existing = store.findCustomer(userId);
    if (existing.isPresent()) {
      return existing.get();
    }
    try {
      var customer =
          Customer.create(
              CustomerCreateParams.builder()
                  .putMetadata("userId", userId.toString())
                  .setDescription("Kartylicious end user " + userId)
                  .build(),
              withIdempotency("customer:" + userId));
      return store.lockOrCreateCustomer(userId, providerName(), customer::getId);
    } catch (StripeException exception) {
      throw setupFailure("Stripe customer creation failed", exception);
    }
  }

  private PaymentProviderSetupException setupFailure(String operation, StripeException exception) {
    var code = exception.getCode();
    LOGGER.warn("{}: {}", operation, code);
    if ("invalid_api_key".equals(code) || "api_key_expired".equals(code)) {
      return new PaymentProviderSetupException(
          "Stripe rejected STRIPE_SECRET_KEY. Use a valid test-mode key starting with sk_test_ "
              + "or rk_test_.",
          exception);
    }
    return new PaymentProviderSetupException(
        "Stripe could not start card setup. Check your test-mode keys and try again.", exception);
  }

  private PaymentMethodSummary summary(PaymentInstrumentEntity instrument) {
    return new PaymentMethodSummary(
        providerName(),
        instrument.getBrand(),
        instrument.getLastFour(),
        instrument.getExpirationMonth(),
        instrument.getExpirationYear());
  }

  private String normalizeBrand(String brand) {
    if (brand == null) {
      throw new PaymentMethodValidationException();
    }
    return switch (brand.toLowerCase(Locale.ROOT)) {
      case "visa" -> "Visa";
      case "mastercard" -> "Mastercard";
      default -> throw new PaymentMethodValidationException();
    };
  }

  private RequestOptions withIdempotency(String key) {
    return RequestOptions.builder()
        .setApiKey(properties.getStripe().getSecretKey())
        .setIdempotencyKey(key)
        .build();
  }

  private UUID uuid(String value) {
    if (value == null || value.isBlank() || "null".equals(value)) {
      return null;
    }
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }

  public static class InvalidWebhookSignatureException extends RuntimeException {
    public InvalidWebhookSignatureException() {
      super("Invalid Stripe webhook signature.");
    }
  }
}
