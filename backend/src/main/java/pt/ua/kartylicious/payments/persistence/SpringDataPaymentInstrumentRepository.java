package pt.ua.kartylicious.payments.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataPaymentInstrumentRepository
    extends JpaRepository<PaymentInstrumentEntity, UUID> {

  List<PaymentInstrumentEntity> findByUserIdAndStatusOrderByCreatedAtDesc(
      UUID userId, PaymentInstrumentEntity.Status status);

  Optional<PaymentInstrumentEntity> findFirstByUserIdAndStatusOrderByCreatedAtDesc(
      UUID userId, PaymentInstrumentEntity.Status status);

  Optional<PaymentInstrumentEntity> findByProviderAndProviderMethodId(
      String provider, String providerMethodId);
}
