package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface SpringDataPaymentAttemptRepository extends JpaRepository<PaymentAttemptEntity, UUID> {

  Optional<PaymentAttemptEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select attempt from PaymentAttemptEntity attempt where attempt.id = :id")
  Optional<PaymentAttemptEntity> lockById(UUID id);

  @Query(
      """
      select attempt.id from PaymentAttemptEntity attempt
      where attempt.state in (
        pt.ua.kartylicious.payments.PaymentAttemptState.AUTHORIZATION_PENDING,
        pt.ua.kartylicious.payments.PaymentAttemptState.RECONCILIATION_REQUIRED,
        pt.ua.kartylicious.payments.PaymentAttemptState.COMPENSATION_PENDING,
        pt.ua.kartylicious.payments.PaymentAttemptState.CANCELLATION_PENDING)
        and (attempt.leaseUntil is null or attempt.leaseUntil < :now)
      order by attempt.createdAt
      """)
  List<UUID> findRecoverableIds(Instant now, org.springframework.data.domain.Pageable pageable);
}
