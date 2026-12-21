package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import pt.ua.kartylicious.bookings.port.DepositAuthorizationOutcome;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentServiceUnavailableException;
import pt.ua.kartylicious.payments.port.PaymentMethodRepository;

@Service
public class RentalPaymentService {
  private final PaymentMethodRepository repository;
  private final PaymentPort paymentPort;
  private final Clock clock;

  public RentalPaymentService(
      PaymentMethodRepository repository, PaymentPort paymentPort, Clock clock) {
    this.repository = repository;
    this.paymentPort = paymentPort;
    this.clock = clock;
  }

  public boolean hasAuthorizedDeposit(UUID accountId, UUID reservationId) {
    try {
      return paymentPort.hasAuthorizedDeposit(accountId, reservationId);
    } catch (DataAccessException exception) {
      throw new PaymentServiceUnavailableException(exception);
    }
  }

  public PaymentMethod requireUsableMethod(UUID accountId) {
    final PaymentMethod method;
    try {
      method =
          repository
              .findByAccountId(accountId)
              .orElseThrow(MissingPaymentMethodException::new);
    } catch (DataAccessException exception) {
      throw new PaymentServiceUnavailableException(exception);
    }
    checkExpiry(method);
    return method;
  }

  public void authorize(PaymentMethod method, UUID operationId) {
    // The card can expire while the reservation waits for a kart lock.
    checkExpiry(method);
    final DepositAuthorizationOutcome outcome;
    try {
      outcome = paymentPort.authorizeSecurityDeposit(method.accountId(), operationId, method.token());
    } catch (DataAccessException exception) {
      throw new PaymentServiceUnavailableException(exception);
    }
    if (outcome == null || !outcome.authorized()) {
      throw new PaymentDeclinedException();
    }
  }

  private void checkExpiry(PaymentMethod method) {
    if (method.expired(clock)) {
      throw new ExpiredPaymentMethodException();
    }
  }
}
