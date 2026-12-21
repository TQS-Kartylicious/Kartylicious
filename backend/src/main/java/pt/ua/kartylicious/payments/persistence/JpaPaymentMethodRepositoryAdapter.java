package pt.ua.kartylicious.payments.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import pt.ua.kartylicious.payments.PaymentMethod;
import pt.ua.kartylicious.payments.port.PaymentMethodRepository;

@Repository
public class JpaPaymentMethodRepositoryAdapter implements PaymentMethodRepository {
  private final SpringDataPaymentMethodRepository repository;

  public JpaPaymentMethodRepositoryAdapter(SpringDataPaymentMethodRepository repository) {
    this.repository = repository;
  }

  @Override
  public Optional<PaymentMethod> findByAccountId(UUID accountId) {
    return repository.findByAccountId(accountId).map(JpaPaymentMethodEntity::toPaymentMethod);
  }

  @Override
  public PaymentMethod save(PaymentMethod method) {
    return repository.saveAndFlush(new JpaPaymentMethodEntity(method)).toPaymentMethod();
  }
}
