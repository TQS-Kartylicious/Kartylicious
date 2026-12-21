package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import pt.ua.kartylicious.payments.PaymentOperationStatus;
import pt.ua.kartylicious.payments.PaymentOperationType;

@Entity
@Table(
    name = "payment_operations",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_payment_operations_idempotency",
            columnNames = {"idempotency_key"}),
    indexes = {@Index(name = "idx_payment_operations_attempt", columnList = "attempt_id")})
public class PaymentOperationEntity {

  @Id private UUID id;

  @Column(name = "attempt_id")
  private UUID attemptId;

  @Column(name = "booking_id")
  private UUID bookingId;

  @Column(name = "ride_id")
  private UUID rideId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 40)
  private PaymentOperationType type;

  @Column(nullable = false)
  private int generation;

  @Column(name = "amount_minor", nullable = false)
  private long amountMinor;

  @Column(nullable = false, length = 3)
  private String currency;

  @Column(name = "idempotency_key", nullable = false, length = 160)
  private String idempotencyKey;

  @Column(nullable = false, length = 16)
  private String provider;

  @Column(name = "provider_object_id", length = 255)
  private String providerObjectId;

  @Column(name = "provider_status", length = 64)
  private String providerStatus;

  @Enumerated(EnumType.STRING)
  @Column(name = "local_status", nullable = false, length = 24)
  private PaymentOperationStatus localStatus;

  @Column(name = "failure_category", length = 64)
  private String failureCategory;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  @Column(nullable = false)
  private long version;

  protected PaymentOperationEntity() {}

  public PaymentOperationEntity(
      UUID id,
      UUID attemptId,
      UUID bookingId,
      UUID rideId,
      PaymentOperationType type,
      int generation,
      long amountMinor,
      String currency,
      String idempotencyKey,
      String provider,
      Instant now) {
    this.id = id;
    this.attemptId = attemptId;
    this.bookingId = bookingId;
    this.rideId = rideId;
    this.type = type;
    this.generation = generation;
    this.amountMinor = amountMinor;
    this.currency = currency;
    this.idempotencyKey = idempotencyKey;
    this.provider = provider;
    this.localStatus = PaymentOperationStatus.PENDING;
    this.createdAt = now;
    this.updatedAt = now;
  }

  public UUID getId() {
    return id;
  }

  public UUID getAttemptId() {
    return attemptId;
  }

  public UUID getBookingId() {
    return bookingId;
  }

  public UUID getRideId() {
    return rideId;
  }

  public PaymentOperationType getType() {
    return type;
  }

  public int getGeneration() {
    return generation;
  }

  public long getAmountMinor() {
    return amountMinor;
  }

  public String getCurrency() {
    return currency;
  }

  public String getIdempotencyKey() {
    return idempotencyKey;
  }

  public String getProvider() {
    return provider;
  }

  public String getProviderObjectId() {
    return providerObjectId;
  }

  public String getProviderStatus() {
    return providerStatus;
  }

  public PaymentOperationStatus getLocalStatus() {
    return localStatus;
  }

  public String getFailureCategory() {
    return failureCategory;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public void recordProviderObject(String providerObjectId, Instant now) {
    this.providerObjectId = providerObjectId;
    this.updatedAt = now;
  }

  public void recordProviderObject(String providerObjectId) {
    recordProviderObject(providerObjectId, Instant.now());
  }

  public void complete(
      PaymentOperationStatus status, String providerStatus, String failureCategory, Instant now) {
    this.localStatus = status;
    this.providerStatus = providerStatus;
    this.failureCategory = failureCategory;
    this.updatedAt = now;
  }
}
