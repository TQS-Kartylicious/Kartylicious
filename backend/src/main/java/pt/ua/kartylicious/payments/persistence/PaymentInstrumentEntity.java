package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "payment_instruments",
    indexes = {
      @Index(name = "idx_payment_instruments_user_status", columnList = "user_id,status"),
      @Index(
          name = "idx_payment_instruments_provider_method",
          columnList = "provider,provider_method_id",
          unique = true)
    })
public class PaymentInstrumentEntity {

  public enum Status {
    ACTIVE,
    SUPERSEDED
  }

  @Id private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(nullable = false, length = 16)
  private String provider;

  @Column(name = "provider_method_id", nullable = false, length = 255)
  private String providerMethodId;

  @Column(nullable = false, length = 32)
  private String brand;

  @Column(name = "last_four", nullable = false, length = 4)
  private String lastFour;

  @Column(name = "expiration_month", nullable = false)
  private int expirationMonth;

  @Column(name = "expiration_year", nullable = false)
  private int expirationYear;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Status status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected PaymentInstrumentEntity() {}

  public PaymentInstrumentEntity(
      UUID id,
      UUID userId,
      String provider,
      String providerMethodId,
      String brand,
      String lastFour,
      int expirationMonth,
      int expirationYear,
      Instant now) {
    this.id = id;
    this.userId = userId;
    this.provider = provider;
    this.providerMethodId = providerMethodId;
    this.brand = brand;
    this.lastFour = lastFour;
    this.expirationMonth = expirationMonth;
    this.expirationYear = expirationYear;
    this.status = Status.ACTIVE;
    this.createdAt = now;
    this.updatedAt = now;
  }

  public UUID getId() {
    return id;
  }

  public UUID getUserId() {
    return userId;
  }

  public String getProvider() {
    return provider;
  }

  public String getProviderMethodId() {
    return providerMethodId;
  }

  public String getBrand() {
    return brand;
  }

  public String getLastFour() {
    return lastFour;
  }

  public int getExpirationMonth() {
    return expirationMonth;
  }

  public int getExpirationYear() {
    return expirationYear;
  }

  public Status getStatus() {
    return status;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public void supersede(Instant now) {
    this.status = Status.SUPERSEDED;
    this.updatedAt = now;
  }

  public void reactivate(Instant now) {
    this.status = Status.ACTIVE;
    this.updatedAt = now;
  }
}
