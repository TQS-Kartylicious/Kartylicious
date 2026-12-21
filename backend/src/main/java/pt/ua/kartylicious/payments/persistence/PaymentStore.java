package pt.ua.kartylicious.payments.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.payments.AuthorizationStatus;

/** Transactional persistence boundary for payment records. */
@Service
public class PaymentStore {
  private final SpringDataPaymentCustomerRepository customers;
  private final SpringDataPaymentInstrumentRepository instruments;
  private final SpringDataPaymentAttemptRepository attempts;
  private final SpringDataPaymentOperationRepository operations;
  private final SpringDataAuthorizationRepository authorizations;
  private final SpringDataSettlementRepository settlements;
  private final SpringDataWebhookEventRepository webhookEvents;

  public PaymentStore(
      SpringDataPaymentCustomerRepository customers,
      SpringDataPaymentInstrumentRepository instruments,
      SpringDataPaymentAttemptRepository attempts,
      SpringDataPaymentOperationRepository operations,
      SpringDataAuthorizationRepository authorizations,
      SpringDataSettlementRepository settlements,
      SpringDataWebhookEventRepository webhookEvents) {
    this.customers = customers;
    this.instruments = instruments;
    this.attempts = attempts;
    this.operations = operations;
    this.authorizations = authorizations;
    this.settlements = settlements;
    this.webhookEvents = webhookEvents;
  }

  @Transactional(readOnly = true)
  public Optional<PaymentCustomerEntity> findCustomer(UUID userId) {
    return customers.findById(userId);
  }

  @Transactional
  public PaymentCustomerEntity saveCustomer(PaymentCustomerEntity customer) {
    return customers.save(customer);
  }

  @Transactional
  public PaymentCustomerEntity lockOrCreateCustomer(
      UUID userId, String provider, java.util.function.Supplier<String> create) {
    return customers
        .findById(userId)
        .orElseGet(
            () ->
                customers.save(
                    new PaymentCustomerEntity(
                        userId, provider, create.get(), Instant.now())));
  }

  @Transactional
  public Optional<PaymentCustomerEntity> lockCustomer(UUID userId) {
    return customers.lockById(userId);
  }

  @Transactional(readOnly = true)
  public List<PaymentInstrumentEntity> activeInstruments(UUID userId) {
    return instruments.findByUserIdAndStatusOrderByCreatedAtDesc(
        userId, PaymentInstrumentEntity.Status.ACTIVE);
  }

  @Transactional(readOnly = true)
  public Optional<PaymentInstrumentEntity> findActiveInstrument(UUID userId) {
    return instruments.findFirstByUserIdAndStatusOrderByCreatedAtDesc(
        userId, PaymentInstrumentEntity.Status.ACTIVE);
  }

  @Transactional(readOnly = true)
  public Optional<PaymentInstrumentEntity> findInstrumentByProviderMethod(
      String provider, String providerMethodId) {
    return instruments.findByProviderAndProviderMethodId(provider, providerMethodId);
  }

  @Transactional
  public PaymentInstrumentEntity saveInstrument(PaymentInstrumentEntity instrument) {
    return instruments.save(instrument);
  }

  @Transactional
  public void supersedeInstruments(UUID userId, UUID exceptId, Instant now) {
    instruments.findByUserIdAndStatusOrderByCreatedAtDesc(
            userId, PaymentInstrumentEntity.Status.ACTIVE)
        .stream()
        .filter(instrument -> !instrument.getId().equals(exceptId))
        .forEach(instrument -> instrument.supersede(now));
    instruments.flush();
  }

  @Transactional
  public PaymentAttemptEntity saveAttempt(PaymentAttemptEntity attempt) {
    return attempts.save(attempt);
  }

  @Transactional(readOnly = true)
  public Optional<PaymentAttemptEntity> findAttempt(UUID attemptId) {
    return attempts.findById(attemptId);
  }

  @Transactional(readOnly = true)
  public Optional<PaymentAttemptEntity> findAttemptByKey(UUID userId, String idempotencyKey) {
    return attempts.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
  }

  @Transactional
  public Optional<PaymentAttemptEntity> lockAttempt(UUID attemptId) {
    return attempts.lockById(attemptId);
  }

  @Transactional(readOnly = true)
  public List<UUID> recoverableAttempts(Instant now, int limit) {
    return attempts.findRecoverableIds(now, PageRequest.of(0, limit));
  }

  @Transactional
  public PaymentOperationEntity saveOperation(PaymentOperationEntity operation) {
    return operations.save(operation);
  }

  @Transactional(readOnly = true)
  public Optional<PaymentOperationEntity> findOperation(UUID operationId) {
    return operations.findById(operationId);
  }

  @Transactional(readOnly = true)
  public Optional<PaymentOperationEntity> findOperationByKey(String idempotencyKey) {
    return operations.findByIdempotencyKey(idempotencyKey);
  }

  @Transactional(readOnly = true)
  public List<PaymentOperationEntity> operationsForAttempt(UUID attemptId) {
    return operations.findByAttemptIdOrderByCreatedAt(attemptId);
  }

  @Transactional(readOnly = true)
  public List<PaymentOperationEntity> operationsForRide(UUID rideId) {
    return operations.findByRideIdOrderByCreatedAt(rideId);
  }

  @Transactional
  public AuthorizationEntity saveAuthorization(AuthorizationEntity authorization) {
    return authorizations.save(authorization);
  }

  @Transactional(readOnly = true)
  public Optional<AuthorizationEntity> currentAuthorizationForAttempt(UUID attemptId) {
    return authorizations.findFirstByAttemptIdAndStatusNotOrderByGenerationDesc(
        attemptId, AuthorizationStatus.FAILED);
  }

  @Transactional(readOnly = true)
  public Optional<AuthorizationEntity> latestAuthorizationForAttempt(UUID attemptId) {
    return authorizations.findFirstByAttemptIdOrderByGenerationDesc(attemptId);
  }

  @Transactional(readOnly = true)
  public Optional<AuthorizationEntity> findAuthorization(UUID authorizationId) {
    return authorizations.findById(authorizationId);
  }

  @Transactional(readOnly = true)
  public Optional<AuthorizationEntity> currentAuthorizationForBooking(UUID bookingId) {
    return authorizations.findFirstByBookingIdAndStatusNotOrderByGenerationDesc(
        bookingId, AuthorizationStatus.FAILED);
  }

  @Transactional(readOnly = true)
  public Optional<AuthorizationEntity> currentAuthorizationForRide(UUID rideId) {
    return authorizations.findFirstByRideIdAndStatusNotOrderByGenerationDesc(
        rideId, AuthorizationStatus.FAILED);
  }

  @Transactional(readOnly = true)
  public Optional<AuthorizationEntity> findAuthorizationByProviderIntent(
      String provider, String intentId) {
    return authorizations.findByProviderAndProviderIntentId(provider, intentId);
  }

  @Transactional(readOnly = true)
  public List<AuthorizationEntity> authorizationsForBooking(UUID bookingId) {
    return authorizations.findByBookingIdAndStatusIn(
        bookingId,
        List.of(
            AuthorizationStatus.PENDING,
            AuthorizationStatus.AUTHORIZED,
            AuthorizationStatus.REQUIRES_ACTION,
            AuthorizationStatus.UNKNOWN));
  }

  @Transactional(readOnly = true)
  public List<AuthorizationEntity> authorizationsExpiringBefore(Instant threshold) {
    return authorizations.findByStatusInAndCaptureBeforeLessThanEqual(
        List.of(AuthorizationStatus.AUTHORIZED, AuthorizationStatus.REQUIRES_ACTION,
            AuthorizationStatus.UNKNOWN),
        threshold);
  }

  @Transactional
  public SettlementEntity saveSettlement(SettlementEntity settlement) {
    return settlements.save(settlement);
  }

  @Transactional(readOnly = true)
  public Optional<SettlementEntity> findSettlement(UUID rideId) {
    return settlements.findById(rideId);
  }

  @Transactional(readOnly = true)
  public List<SettlementEntity> recoverableSettlements(int limit) {
    return settlements.findByStatusInOrderByCreatedAt(
        List.of(
            pt.ua.kartylicious.payments.SettlementStatus.PENDING,
            pt.ua.kartylicious.payments.SettlementStatus.PARTIALLY_PAID),
        PageRequest.of(0, limit));
  }

  @Transactional
  public boolean recordWebhookEvent(
      String eventId, String type, String objectId, Instant receivedAt) {
    var existing = webhookEvents.findById(eventId);
    if (existing.isPresent()) {
      // Only a previously failed attempt may be replayed; processed events stay idempotent.
      if (!"RETRY_REQUIRED".equals(existing.get().getOutcome())) {
        return false;
      }
      existing.get().complete("RECEIVED", receivedAt);
      webhookEvents.save(existing.get());
      return true;
    }
    webhookEvents.save(
        new WebhookEventEntity(eventId, type, objectId, "RECEIVED", receivedAt, null));
    return true;
  }

  @Transactional
  public void completeWebhookEvent(String eventId, String outcome, Instant processedAt) {
    webhookEvents
        .findById(eventId)
        .ifPresent(
            event -> {
              event.complete(outcome, processedAt);
              webhookEvents.save(event);
            });
  }
}
