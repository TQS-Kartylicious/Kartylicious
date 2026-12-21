package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.bookings.port.CardDetails;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.payments.port.PaymentMethodConflictException;
import pt.ua.kartylicious.payments.port.PaymentMethodRepository;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@Service
public class PaymentMethodService {
  private final PaymentMethodRepository repository;
  private final PaymentPort paymentPort;
  private final UserAccountRepository userAccountRepository;
  private final CardValidator validator;
  private final Clock clock;

  public PaymentMethodService(
      PaymentMethodRepository repository,
      PaymentPort paymentPort,
      UserAccountRepository userAccountRepository,
      CardValidator validator,
      Clock clock) {
    this.repository = repository;
    this.paymentPort = paymentPort;
    this.userAccountRepository = userAccountRepository;
    this.validator = validator;
    this.clock = clock;
  }

  @Transactional
  public PaymentMethod save(PaymentMethodRequest request, UUID accountId) {
    userAccountRepository.lockById(accountId).orElseThrow();
    var card = request.toCardDetails();
    var validated = validator.validate(card);
    if (repository.findByAccountId(accountId).isPresent()) {
      throw new PaymentMethodAlreadyExistsException();
    }
    var normalizedCard =
        new CardDetails(
            validated.number(), validated.expiryMonth(), validated.expiryYear(), card.cvc());
    var tokenized =
        paymentPort.tokenize(normalizedCard).orElseThrow(InvalidCardDetailsException::new);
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

  @Transactional
  public PaymentMethod replace(
      PaymentMethodRequest request, UUID accountId, String expectedEtag) {
    if (expectedEtag == null || expectedEtag.isBlank()) {
      throw new PaymentMethodPreconditionRequiredException();
    }
    userAccountRepository.lockById(accountId).orElseThrow();
    var existing =
        repository
            .findByAccountId(accountId)
            .orElseThrow(PaymentMethodPreconditionFailedException::new);
    if (!existing.etag().equals(normalizeEtag(expectedEtag))) {
      throw new PaymentMethodPreconditionFailedException();
    }
    var card = request == null ? null : request.toCardDetails();
    var validated = validator.validate(card);
    var normalizedCard =
        new CardDetails(
            validated.number(), validated.expiryMonth(), validated.expiryYear(), card.cvc());
    var tokenized =
        paymentPort.tokenize(normalizedCard).orElseThrow(InvalidCardDetailsException::new);
    var now = clock.instant();
    var updated =
        new PaymentMethod(
            existing.id(),
            accountId,
            tokenized.token(),
            tokenized.brand(),
            tokenized.lastFourDigits(),
            validated.expiryMonth(),
            validated.expiryYear(),
            existing.version(),
            existing.createdAt(),
            now);
    try {
      return repository.save(updated);
    } catch (PaymentMethodConflictException exception) {
      throw new PaymentMethodPreconditionFailedException();
    }
  }

  @Transactional
  public void delete(UUID accountId, String expectedEtag) {
    if (expectedEtag == null || expectedEtag.isBlank()) {
      throw new PaymentMethodPreconditionRequiredException();
    }
    userAccountRepository.lockById(accountId).orElseThrow();
    var existing =
        repository
            .findByAccountId(accountId)
            .orElseThrow(PaymentMethodPreconditionFailedException::new);
    if (!existing.etag().equals(normalizeEtag(expectedEtag))) {
      throw new PaymentMethodPreconditionFailedException();
    }
    try {
      repository.delete(existing);
    } catch (PaymentMethodConflictException exception) {
      throw new PaymentMethodPreconditionFailedException();
    }
    paymentPort.removeToken(existing.token());
  }

  private static String normalizeEtag(String etag) {
    var value = etag.trim();
    if (value.startsWith("W/")) {
      value = value.substring(2);
    }
    if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
      value = value.substring(1, value.length() - 1);
    }
    return value;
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
