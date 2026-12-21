package pt.ua.kartylicious.payments.port;

import java.util.Optional;
import java.util.UUID;
import pt.ua.kartylicious.payments.PaymentMethod;

public interface PaymentMethodRepository {
  Optional<PaymentMethod> findByAccountId(UUID accountId);

  PaymentMethod save(PaymentMethod method);

  void delete(PaymentMethod method);
}
