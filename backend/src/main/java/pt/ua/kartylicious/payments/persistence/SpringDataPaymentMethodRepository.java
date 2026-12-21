package pt.ua.kartylicious.payments.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataPaymentMethodRepository extends JpaRepository<JpaPaymentMethodEntity, UUID> {
  Optional<JpaPaymentMethodEntity> findByAccountId(UUID accountId);
}
