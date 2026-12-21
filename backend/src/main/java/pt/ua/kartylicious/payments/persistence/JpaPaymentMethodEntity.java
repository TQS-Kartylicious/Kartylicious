package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import pt.ua.kartylicious.payments.PaymentMethod;
import pt.ua.kartylicious.registration.persistence.JpaUserAccountEntity;

@Entity
@Table(
    name = "payment_methods",
    uniqueConstraints =
        @UniqueConstraint(name = "uk_payment_methods_account_id", columnNames = "account_id"))
class JpaPaymentMethodEntity {
  @Id private UUID id;

  @Column(name = "account_id", nullable = false)
  private UUID accountId;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(
      name = "account_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_payment_methods_account_id"))
  private JpaUserAccountEntity account;

  @Column(nullable = false, length = 255)
  private String token;

  @Column(nullable = false, length = 32)
  private String brand;

  @Column(name = "last_four_digits", nullable = false, length = 4)
  private String lastFourDigits;

  @Column(name = "expiry_month", nullable = false)
  private int expiryMonth;

  @Column(name = "expiry_year", nullable = false)
  private int expiryYear;

  @Version
  @Column(nullable = false)
  private Long version;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected JpaPaymentMethodEntity() {}

  JpaPaymentMethodEntity(PaymentMethod method) {
    this.id = method.id();
    this.accountId = method.accountId();
    this.token = method.token();
    this.brand = method.brand();
    this.lastFourDigits = method.lastFourDigits();
    this.expiryMonth = method.expiryMonth();
    this.expiryYear = method.expiryYear();
    this.version = method.version() == 0L ? null : method.version();
    this.createdAt = method.createdAt();
    this.updatedAt = method.updatedAt();
  }

  void updateFrom(PaymentMethod method) {
    this.token = method.token();
    this.brand = method.brand();
    this.lastFourDigits = method.lastFourDigits();
    this.expiryMonth = method.expiryMonth();
    this.expiryYear = method.expiryYear();
    this.updatedAt = method.updatedAt();
  }

  PaymentMethod toPaymentMethod() {
    return new PaymentMethod(
        id,
        accountId,
        token,
        brand,
        lastFourDigits,
        expiryMonth,
        expiryYear,
        version == null ? 0L : version,
        createdAt,
        updatedAt);
  }
}
