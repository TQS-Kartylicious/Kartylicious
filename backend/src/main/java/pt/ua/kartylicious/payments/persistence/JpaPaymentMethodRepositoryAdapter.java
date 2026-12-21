package pt.ua.kartylicious.payments.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;
import pt.ua.kartylicious.payments.PaymentMethod;
import pt.ua.kartylicious.payments.port.PaymentMethodConflictException;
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
    var existing = repository.findById(method.id());
    if (existing.isPresent()) {
      var entity = existing.get();
      if (method.version() != entity.toPaymentMethod().version()) {
        throw new PaymentMethodConflictException();
      }
      entity.updateFrom(method);
      try {
        return repository.saveAndFlush(entity).toPaymentMethod();
      } catch (OptimisticLockingFailureException exception) {
        throw new PaymentMethodConflictException();
      }
    }
    return repository.saveAndFlush(new JpaPaymentMethodEntity(method)).toPaymentMethod();
  }

  @Override
  public void delete(PaymentMethod method) {
    var entity =
        repository.findById(method.id()).orElseThrow(PaymentMethodConflictException::new);
    if (method.version() != entity.toPaymentMethod().version()) {
      throw new PaymentMethodConflictException();
    }
    try {
      repository.delete(entity);
      repository.flush();
    } catch (OptimisticLockingFailureException exception) {
      throw new PaymentMethodConflictException();
    }
  }
}
