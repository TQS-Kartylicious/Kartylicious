package pt.ua.kartylicious.bookings;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.bookings.port.PaymentCardDetails;
import pt.ua.kartylicious.bookings.port.PaymentMethodSummary;
import pt.ua.kartylicious.bookings.port.PaymentPort;

@Service
public class PaymentMethodService {
  private final PaymentPort paymentPort;

  public PaymentMethodService(PaymentPort paymentPort) {
    this.paymentPort = paymentPort;
  }

  @Transactional(readOnly = true)
  public Optional<PaymentMethodSummary> find(UUID userId) {
    return paymentPort.findPaymentMethod(userId);
  }

  @Transactional
  public PaymentMethodSummary save(UUID userId, PaymentCardDetails details) {
    return paymentPort.savePaymentMethod(userId, details);
  }
}
