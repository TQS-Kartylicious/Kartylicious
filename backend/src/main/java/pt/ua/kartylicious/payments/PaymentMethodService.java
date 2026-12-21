package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.payments.port.PaymentMethodRepository;

@Service
public class PaymentMethodService {
  private final PaymentMethodRepository repository;
  private final PaymentPort paymentPort;
  private final CardValidator validator;
  private final Clock clock;

  public PaymentMethodService(
      PaymentMethodRepository repository,
      PaymentPort paymentPort,
      CardValidator validator,
      Clock clock) {
    this.repository = repository;
    this.paymentPort = paymentPort;
    this.validator = validator;
    this.clock = clock;
  }

  @Transactional
  public PaymentMethod save(PaymentMethodRequest request, UUID accountId) {
    var card = request.toCardDetails();
    var validated = validator.validate(card);
    if (repository.findByAccountId(accountId).isPresent()) {
      throw new PaymentMethodAlreadyExistsException();
    }
    var tokenized =
        paymentPort.tokenize(card).orElseThrow(InvalidCardDetailsException::new);
    var now = clock.instant();
    var method =
        new PaymentMethod(
            UUID.randomUUID(),
            accountId,
            tokenized.token(),
            tokenized.brand(),
            tokenized.lastFourDigits(),
            validated.expiryMonth(),
            validated.expiryYear(),
            0L,
            now,
            now);
    try {
      return repository.save(method);
    } catch (DataIntegrityViolationException exception) {
      throw new PaymentMethodAlreadyExistsException();
    }
  }

  @Transactional(readOnly = true)
  public Optional<PaymentMethod> find(UUID accountId) {
    return repository.findByAccountId(accountId);
  }

  public PaymentMethodResponse toResponse(PaymentMethod method) {
    return new PaymentMethodResponse(
        method.brand(),
        method.lastFourDigits(),
        method.expiryMonth(),
        method.expiryYear(),
        method.expired(clock));
  }
}
