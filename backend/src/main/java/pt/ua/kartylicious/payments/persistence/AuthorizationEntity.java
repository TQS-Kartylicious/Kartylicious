package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import pt.ua.kartylicious.payments.AuthorizationStatus;

/**
 * One deposit authorization generation. The record intentionally has no PaymentMethod ID: the
 * provider intent already pins the method used at authorization time.
 */
@Entity
@Table(
    name = "payment_authorization_generations",
    uniqueConstraints = {
      @UniqueConstraint(
          name = "uk_authorization_generation_booking",
          columnNames = {"booking_id", "generation"}),
      @UniqueConstraint(
          name = "uk_authorization_provider_intent",
          columnNames = {"provider", "provider_intent_id"})
    },
    indexes = {
      @Index(name = "idx_authorization_attempt", columnList = "attempt_id"),
      @Index(name = "idx_authorization_capture_before", columnList = "capture_before")
    })
public class AuthorizationEntity {

  @Id private UUID id;

  @Column(name = "attempt_id", nullable = false)
  private UUID attemptId;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "booking_id")
  private UUID bookingId;

  @Column(name = "ride_id")
  private UUID rideId;

  @Column(nullable = false)
  private int generation;

  @Column(name = "amount_minor", nullable = false)
  private long amountMinor;

  @Column(nullable = false, length = 3)
  private String currency;

  @Column(nullable = false, length = 16)
  private String provider;

  @Column(name = "provider_intent_id", length = 255)
  private String providerIntentId;

  @Column(name = "provider_status", length = 64)
  private String providerStatus;

  @Column(name = "capture_before")
  private Instant captureBefore;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 24)
  private AuthorizationStatus status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected AuthorizationEntity() {}

  public AuthorizationEntity(
      UUID id,
      UUID attemptId,
      UUID userId,
      UUID bookingId,
      UUID rideId,
      int generation,
      long amountMinor,
      String currency,
      String provider,
      String providerIntentId,
      String providerStatus,
      AuthorizationStatus status,
      Instant captureBefore,
      Instant now) {
    this.id = id;
    this.attemptId = attemptId;
    this.userId = userId;
    this.bookingId = bookingId;
    this.rideId = rideId;
    this.generation = generation;
    this.amountMinor = amountMinor;
    this.currency = currency;
    this.provider = provider;
    this.providerIntentId = providerIntentId;
    this.providerStatus = providerStatus;
    this.status = status;
    this.captureBefore = captureBefore;
    this.createdAt = now;
    this.updatedAt = now;
  }

  public UUID getId() {
    return id;
  }

  public UUID getAttemptId() {
    return attemptId;
  }

  public UUID getUserId() {
    return userId;
  }

  public UUID getBookingId() {
    return bookingId;
  }

  public UUID getRideId() {
    return rideId;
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

  public String getProvider() {
    return provider;
  }

  public String getProviderIntentId() {
    return providerIntentId;
  }

  public String getProviderStatus() {
    return providerStatus;
  }

  public Instant getCaptureBefore() {
    return captureBefore;
  }

  public AuthorizationStatus getStatus() {
    return status;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public BigDecimal amount() {
    return BigDecimal.valueOf(amountMinor, 2);
  }

  public void recordProvider(
      String providerIntentId, String providerStatus, AuthorizationStatus status,
      Instant captureBefore, Instant now) {
    if (providerIntentId != null) {
      this.providerIntentId = providerIntentId;
    }
    updateProvider(providerStatus, status, captureBefore, now);
  }

  public void updateProvider(
      String providerStatus, AuthorizationStatus status, Instant captureBefore, Instant now) {
    this.providerStatus = providerStatus;
    this.status = status;
    if (captureBefore != null) {
      this.captureBefore = captureBefore;
    }
    this.updatedAt = now;
  }

  public void markReleased(Instant now) {
    updateProvider("canceled", AuthorizationStatus.RELEASED, captureBefore, now);
  }

  public void markCaptured(Instant now) {
    updateProvider("succeeded", AuthorizationStatus.CAPTURED, captureBefore, now);
  }
}
