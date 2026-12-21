package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import pt.ua.kartylicious.payments.DepositAmount;
import pt.ua.kartylicious.payments.PaymentAttemptState;
import pt.ua.kartylicious.payments.PaymentAttemptType;

@Entity
@Table(
    name = "payment_attempts",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_payment_attempts_user_key",
            columnNames = {"user_id", "idempotency_key"}))
public class PaymentAttemptEntity {

  @Id private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "idempotency_key", nullable = false, length = 128)
  private String idempotencyKey;

  @Column(name = "payload_hash", nullable = false, length = 64)
  private String payloadHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private PaymentAttemptType type;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private PaymentAttemptState state;

  @Column(name = "hub_id", length = 128)
  private String hubId;

  @Column(name = "kart_id", length = 128)
  private String kartId;

  @Column(name = "deposit_amount_minor", nullable = false)
  private long depositAmountMinor;

  @Column(name = "booking_id")
  private UUID bookingId;

  @Column(name = "ride_id")
  private UUID rideId;

  @Column(name = "authorization_id")
  private UUID authorizationId;

  @Column(name = "recovery_info", length = 1024)
  private String recoveryInfo;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Column(name = "lease_owner", length = 128)
  private String leaseOwner;

  @Column(name = "lease_until")
  private Instant leaseUntil;

  @Version
  @Column(nullable = false)
  private long version;

  protected PaymentAttemptEntity() {}

  public PaymentAttemptEntity(
      UUID id,
      UUID userId,
      String idempotencyKey,
      String payloadHash,
      PaymentAttemptType type,
      String hubId,
      String kartId,
      Instant now) {
    this(
        id,
        userId,
        idempotencyKey,
        payloadHash,
        type,
        hubId,
        kartId,
        DepositAmount.DEFAULT_MINOR,
        now);
  }

  public PaymentAttemptEntity(
      UUID id,
      UUID userId,
      String idempotencyKey,
      String payloadHash,
      PaymentAttemptType type,
      String hubId,
      String kartId,
      long depositAmountMinor,
      Instant now) {
    this.id = id;
    this.userId = userId;
    this.idempotencyKey = idempotencyKey;
    this.payloadHash = payloadHash;
    this.type = type;
    this.hubId = hubId;
    this.kartId = kartId;
    this.depositAmountMinor = depositAmountMinor;
    this.state = PaymentAttemptState.CREATED;
    this.createdAt = now;
    this.updatedAt = now;
  }

  public UUID getId() {
    return id;
  }

  public UUID getUserId() {
    return userId;
  }

  public String getIdempotencyKey() {
    return idempotencyKey;
  }

  public String getPayloadHash() {
    return payloadHash;
  }

  public PaymentAttemptType getType() {
    return type;
  }

  public PaymentAttemptState getState() {
    return state;
  }

  public String getHubId() {
    return hubId;
  }

  public String getKartId() {
    return kartId;
  }

  public long getDepositAmountMinor() {
    return depositAmountMinor;
  }

  public UUID getBookingId() {
    return bookingId;
  }

  public UUID getRideId() {
    return rideId;
  }

  public UUID getAuthorizationId() {
    return authorizationId;
  }

  public String getRecoveryInfo() {
    return recoveryInfo;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public String getLeaseOwner() {
    return leaseOwner;
  }

  public Instant getLeaseUntil() {
    return leaseUntil;
  }

  public long getVersion() {
    return version;
  }

  public void transitionTo(PaymentAttemptState next, Instant now) {
    if (!state.canTransitionTo(next)) {
      throw new IllegalStateException("Illegal payment attempt transition " + state + " -> " + next);
    }
    this.state = next;
    this.updatedAt = now;
  }

  public void attachAuthorization(UUID authorizationId, Instant now) {
    this.authorizationId = authorizationId;
    this.updatedAt = now;
  }

  public void attachBooking(UUID bookingId, Instant now) {
    this.bookingId = bookingId;
    this.updatedAt = now;
  }

  public void attachRide(UUID rideId, Instant now) {
    this.rideId = rideId;
    this.updatedAt = now;
  }

  public void recoveryInfo(String recoveryInfo) {
    this.recoveryInfo = recoveryInfo;
  }

  public void lease(String owner, Instant until) {
    this.leaseOwner = owner;
    this.leaseUntil = until;
  }

  public void clearLease() {
    this.leaseOwner = null;
    this.leaseUntil = null;
  }
}
