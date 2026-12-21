package pt.ua.kartylicious.payments.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataPaymentOperationRepository
    extends JpaRepository<PaymentOperationEntity, UUID> {

  List<PaymentOperationEntity> findByAttemptIdOrderByCreatedAt(UUID attemptId);

  Optional<PaymentOperationEntity> findByIdempotencyKey(String idempotencyKey);

  List<PaymentOperationEntity> findByRideIdOrderByCreatedAt(UUID rideId);
}
