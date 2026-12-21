package pt.ua.kartylicious.bookings.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import pt.ua.kartylicious.bookings.port.DepositAuthorizationOutcome;

@Entity
@Table(name = "simulated_payment_tokens")
class SimulatedPaymentTokenEntity {
  @Id
  @Column(length = 255)
  private String token;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private DepositAuthorizationOutcome outcome;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected SimulatedPaymentTokenEntity() {}
}
