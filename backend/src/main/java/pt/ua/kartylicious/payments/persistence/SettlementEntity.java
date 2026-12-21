package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import pt.ua.kartylicious.payments.SettlementStatus;

@Entity
@Table(name = "ride_settlements")
public class SettlementEntity {

  @Id
  @Column(name = "ride_id", nullable = false)
  private UUID rideId;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "authorization_id")
  private UUID authorizationId;

  @Column(name = "fare_minor", nullable = false)
  private long fareMinor;

  @Column(name = "deposit_captured_minor", nullable = false)
  private long depositCapturedMinor;

  @Column(name = "additional_charge_minor", nullable = false)
  private long additionalChargeMinor;

  @Column(name = "released_minor", nullable = false)
  private long releasedMinor;

  @Column(name = "paid_minor", nullable = false)
  private long paidMinor;

  @Column(nullable = false, length = 3)
  private String currency;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 24)
  private SettlementStatus status;

  @Column(name = "provider_status", length = 64)
  private String providerStatus;

  @Column(name = "failure_category", length = 64)
  private String failureCategory;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected SettlementEntity() {}

  public SettlementEntity(
      UUID rideId,
      UUID userId,
      UUID authorizationId,
      long fareMinor,
      String currency,
      Instant now) {
    this.rideId = rideId;
    this.userId = userId;
    this.authorizationId = authorizationId;
    this.fareMinor = fareMinor;
    this.currency = currency;
    this.status = SettlementStatus.PENDING;
    this.createdAt = now;
    this.updatedAt = now;
  }

  public UUID getRideId() {
    return rideId;
  }

  public UUID getUserId() {
    return userId;
  }

  public UUID getAuthorizationId() {
    return authorizationId;
  }

  public long getFareMinor() {
    return fareMinor;
  }

  public long getDepositCapturedMinor() {
    return depositCapturedMinor;
  }

  public long getAdditionalChargeMinor() {
    return additionalChargeMinor;
  }

  public long getReleasedMinor() {
    return releasedMinor;
  }

  public long getPaidMinor() {
    return paidMinor;
  }

  public String getCurrency() {
    return currency;
  }

  public SettlementStatus getStatus() {
    return status;
  }

  public String getProviderStatus() {
    return providerStatus;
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

  public BigDecimal fare() {
    return BigDecimal.valueOf(fareMinor, 2);
  }

  public BigDecimal paid() {
    return BigDecimal.valueOf(paidMinor, 2);
  }

  public void recordDepositCapture(long capturedMinor, String providerStatus, Instant now) {
    if (depositCapturedMinor > 0) {
      this.providerStatus = providerStatus;
      this.updatedAt = now;
      return;
    }
    this.depositCapturedMinor = capturedMinor;
    this.paidMinor += capturedMinor;
    this.providerStatus = providerStatus;
    refreshStatus(now);
  }

  public void recordAdditionalCharge(long chargedMinor, String providerStatus, Instant now) {
    if (additionalChargeMinor > 0) {
      this.providerStatus = providerStatus;
      this.updatedAt = now;
      return;
    }
    this.additionalChargeMinor = chargedMinor;
    this.paidMinor += chargedMinor;
    this.providerStatus = providerStatus;
    refreshStatus(now);
  }

  public void recordReleased(long releasedMinor, Instant now) {
    this.releasedMinor = Math.max(this.releasedMinor, releasedMinor);
    this.updatedAt = now;
  }

  public void recordFailure(SettlementStatus status, String category, Instant now) {
    this.status = status;
    this.failureCategory = category;
    this.updatedAt = now;
  }

  public void refreshStatus(Instant now) {
    if (paidMinor >= fareMinor) {
      this.status = SettlementStatus.SETTLED;
    } else if (paidMinor > 0) {
      this.status = SettlementStatus.PARTIALLY_PAID;
    } else {
      this.status = SettlementStatus.PENDING;
    }
    this.updatedAt = now;
  }
}
