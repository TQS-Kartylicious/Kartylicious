package pt.ua.kartylicious.payments.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface SpringDataPaymentCustomerRepository
    extends JpaRepository<PaymentCustomerEntity, UUID> {

  boolean existsByProviderAndProviderCustomerId(String provider, String providerCustomerId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select customer from PaymentCustomerEntity customer where customer.userId = :userId")
  Optional<PaymentCustomerEntity> lockById(UUID userId);
}
