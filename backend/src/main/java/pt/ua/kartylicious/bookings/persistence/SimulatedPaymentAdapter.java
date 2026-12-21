package pt.ua.kartylicious.bookings.persistence;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import pt.ua.kartylicious.bookings.PaymentMethodValidationException;
import pt.ua.kartylicious.bookings.port.PaymentMethodSummary;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.payments.AuthorizationStatus;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentInstrumentEntity;
import pt.ua.kartylicious.payments.persistence.PaymentStore;

/**
 * Simulator for automated tests and explicitly selected simulated environments. It never accepts a
 * PAN or CVV: the browser submits a synthetic setup token that only carries brand, last four and
 * expiry.
 */
@Repository
@ConditionalOnProperty(name = "payment.provider", havingValue = "simulated")
public class SimulatedPaymentAdapter implements PaymentPort {
  private static final String SETUP_PREFIX = "simsetup_";

  private final PaymentStore store;
  private final Clock clock;
  private final UUID declineUserId;

  public SimulatedPaymentAdapter(
      PaymentStore store,
      Clock clock,
      @Value("${payment.simulated.decline-user-id:}") String decline) {
    this.store = store;
    this.clock = clock;
    this.declineUserId = decline == null || decline.isBlank() ? null : UUID.fromString(decline);
  }

  @Override
  public String providerName() {
    return "simulated";
  }

  @Override
  public SetupSession createSetupSession(UUID userId) {
    if (userId == null) {
      throw new IllegalArgumentException("User id is required.");
    }
    // The simulator has no browser SDK, so the setup session itself is the synthetic token the
    // client confirms. It carries only brand, last four and expiry; never a PAN or CVV. Updating an
    // existing synthetic card alternates to the other supported synthetic brand so the update flow
    // is observable end to end.
    var active = store.findActiveInstrument(userId);
    var token =
        active.isPresent() && "4242".equals(active.get().getLastFour())
            ? SETUP_PREFIX + "mastercard_4444_12_2099"
            : SETUP_PREFIX + "visa_4242_12_2099";
    return new SetupSession(providerName(), token, null, null);
  }

  @Override
  public Optional<PaymentMethodSummary> completeSetup(UUID userId, String setupIntentId) {
    var summary = parseSetupToken(setupIntentId);
    var now = clock.instant();
    ensureCustomer(userId, now);
    store.lockCustomer(userId);
    // Scope the stored simulator method id per user so every user can add the same synthetic card.
    var storedMethodId = userId + ":" + setupIntentId;
    var instrument =
        store
            .findInstrumentByProviderMethod(providerName(), storedMethodId)
            .orElseGet(
                () ->
                    new PaymentInstrumentEntity(
                        UUID.randomUUID(),
                        userId,
                        providerName(),
                        storedMethodId,
                        summary.brand(),
                        summary.lastFour(),
                        summary.expirationMonth(),
                        summary.expirationYear(),
                        now));
    if (instrument.getStatus() != PaymentInstrumentEntity.Status.ACTIVE) {
      instrument.reactivate(now);
    }
    store.saveInstrument(instrument);
    store.supersedeInstruments(userId, instrument.getId(), now);
    return Optional.of(
        new PaymentMethodSummary(
            providerName(),
            summary.brand(),
            summary.lastFour(),
            summary.expirationMonth(),
            summary.expirationYear()));
  }

  @Override
  public Optional<PaymentMethodSummary> findPaymentMethod(UUID userId) {
    return store
        .findActiveInstrument(userId)
        .filter(instrument -> providerName().equals(instrument.getProvider()))
        .map(
            instrument ->
                new PaymentMethodSummary(
                    providerName(),
                    instrument.getBrand(),
                    instrument.getLastFour(),
                    instrument.getExpirationMonth(),
                    instrument.getExpirationYear()));
  }

  @Override
  public boolean hasPaymentMethod(UUID userId) {
    return userId != null && findPaymentMethod(userId).isPresent();
  }

  @Override
  public AuthorizationResult authorizeDeposit(AuthorizationRequest request) {
    if (declineUserId != null && declineUserId.equals(request.userId())) {
      return AuthorizationResult.declined(null, "declined");
    }
    if (store.findActiveInstrument(request.userId()).isEmpty()) {
      return AuthorizationResult.declined(null, "no_payment_method");
    }
    var authorizationId = deterministicId("sim-auth", request.idempotencyKey());
    var captureBefore = clock.instant().plusSeconds(7L * 24 * 60 * 60);
    return AuthorizationResult.authorized(
        "sim_pi_" + authorizationId, "requires_capture", captureBefore);
  }

  @Override
  public AuthorizationResult retrieveAuthorization(String providerIntentId) {
    return store
        .findAuthorizationByProviderIntent(providerName(), providerIntentId)
        .map(this::toResult)
        .orElseGet(() -> AuthorizationResult.unknown(providerIntentId));
  }

  @Override
  public ReleaseResult releaseAuthorization(String providerIntentId) {
    var authorization = store.findAuthorizationByProviderIntent(providerName(), providerIntentId);
    if (authorization.isEmpty()) {
      return new ReleaseResult(true, false, "already_released");
    }
    var current = authorization.get();
    if (current.getStatus() == AuthorizationStatus.RELEASED
        || current.getStatus() == AuthorizationStatus.CAPTURED) {
      return new ReleaseResult(true, false, current.getProviderStatus());
    }
    if (current.getStatus() == AuthorizationStatus.EXPIRED) {
      return new ReleaseResult(true, false, "expired");
    }
    current.markReleased(clock.instant());
    store.saveAuthorization(current);
    return new ReleaseResult(true, false, "canceled");
  }

  @Override
  public ChargeResult captureDeposit(
      String providerIntentId, long amountMinor, String idempotencyKey) {
    var authorization = store.findAuthorizationByProviderIntent(providerName(), providerIntentId);
    if (authorization.isEmpty()) {
      return ChargeResult.unknown(providerIntentId);
    }
    var current = authorization.get();
    if (amountMinor < 0 || amountMinor > current.getAmountMinor()) {
      return ChargeResult.failed(providerIntentId, "amount_mismatch", "amount_mismatch");
    }
    if (current.getStatus() == AuthorizationStatus.RELEASED
        || current.getStatus() == AuthorizationStatus.EXPIRED) {
      return ChargeResult.failed(providerIntentId, current.getProviderStatus(), "authorization_closed");
    }
    if (current.getStatus() != AuthorizationStatus.CAPTURED) {
      current.markCaptured(clock.instant());
      store.saveAuthorization(current);
    }
    return ChargeResult.succeeded(amountMinor, providerIntentId, "succeeded");
  }

  @Override
  public ChargeResult chargeOffSession(OffSessionChargeRequest request) {
    if (declineUserId != null && declineUserId.equals(request.userId())) {
      return ChargeResult.failed(null, "declined", "declined");
    }
    if (store.findActiveInstrument(request.userId()).isEmpty()) {
      return ChargeResult.failed(null, "no_payment_method", "no_payment_method");
    }
    var objectId = "sim_charge_" + deterministicId("sim-charge", request.idempotencyKey());
    return ChargeResult.succeeded(request.amountMinor(), objectId, "succeeded");
  }

  @Override
  public WebhookEvent parseWebhook(String payload, String signatureHeader) {
    throw new UnsupportedOperationException("The simulated provider does not send webhooks.");
  }

  private void ensureCustomer(UUID userId, Instant now) {
    try {
      store.lockOrCreateCustomer(userId, providerName(), () -> "sim_cus_" + userId);
    } catch (RuntimeException exception) {
      // A concurrent first setup may have created the row; the unique key protects us.
      if (store.findCustomer(userId).isEmpty()) {
        throw exception;
      }
    }
  }

  private AuthorizationResult toResult(AuthorizationEntity authorization) {
    return switch (authorization.getStatus()) {
      case AUTHORIZED ->
          AuthorizationResult.authorized(
              authorization.getProviderIntentId(),
              authorization.getProviderStatus(),
              authorization.getCaptureBefore());
      case REQUIRES_ACTION, PENDING, UNKNOWN ->
          AuthorizationResult.requiresAction(
              authorization.getProviderIntentId(), authorization.getProviderStatus(), null);
      case RELEASED, EXPIRED ->
          AuthorizationResult.declined(
              authorization.getProviderIntentId(), authorization.getProviderStatus());
      case CAPTURED ->
          AuthorizationResult.captured(
              authorization.getProviderIntentId(), authorization.getAmountMinor());
      case FAILED ->
          AuthorizationResult.declined(
              authorization.getProviderIntentId(), authorization.getProviderStatus());
    };
  }

  private PaymentMethodSummary parseSetupToken(String setupIntentId) {
    if (setupIntentId == null || !setupIntentId.startsWith(SETUP_PREFIX)) {
      throw new PaymentMethodValidationException();
    }
    var parts = setupIntentId.substring(SETUP_PREFIX.length()).split("_");
    if (parts.length != 4) {
      throw new PaymentMethodValidationException();
    }
    var brand = switch (parts[0].toLowerCase(Locale.ROOT)) {
      case "visa" -> "Visa";
      case "mastercard" -> "Mastercard";
      default -> throw new PaymentMethodValidationException();
    };
    if (!parts[1].matches("[0-9]{4}")) {
      throw new PaymentMethodValidationException();
    }
    int month;
    int year;
    try {
      month = Integer.parseInt(parts[2]);
      year = Integer.parseInt(parts[3]);
    } catch (NumberFormatException exception) {
      throw new PaymentMethodValidationException();
    }
    if (month < 1
        || month > 12
        || year < 1000
        || year > 9999
        || YearMonth.of(year, month).isBefore(YearMonth.now(clock))) {
      throw new PaymentMethodValidationException();
    }
    return new PaymentMethodSummary(brand, parts[1], month, year);
  }

  private UUID deterministicId(String scope, String key) {
    return UUID.nameUUIDFromBytes((scope + ":" + key).getBytes(StandardCharsets.UTF_8));
  }

}
