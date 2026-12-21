package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_customers")
public class PaymentCustomerEntity {
  @Id
  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(nullable = false, length = 16)
  private String provider;

  @Column(name = "provider_customer_id", nullable = false, unique = true, length = 255)
  private String providerCustomerId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected PaymentCustomerEntity() {}

  public PaymentCustomerEntity(
      UUID userId, String provider, String providerCustomerId, Instant now) {
    this.userId = userId;
    this.provider = provider;
    this.providerCustomerId = providerCustomerId;
    this.createdAt = now;
    this.updatedAt = now;
  }

  public UUID getUserId() {
    return userId;
  }

  public String getProvider() {
    return provider;
  }

  public String getProviderCustomerId() {
    return providerCustomerId;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public void touch(Instant now) {
    this.updatedAt = now;
  }
}
