package pt.ua.kartylicious.bookings.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "payment_methods")
class PaymentMethodEntity {
  @Id
  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "payment_token", nullable = false, unique = true)
  private UUID paymentToken;

  @Column(nullable = false, length = 16)
  private String brand;

  @Column(name = "last_four", nullable = false, length = 4)
  private String lastFour;

  @Column(name = "expiration_month", nullable = false)
  private int expirationMonth;

  @Column(name = "expiration_year", nullable = false)
  private int expirationYear;

  protected PaymentMethodEntity() {}
}
