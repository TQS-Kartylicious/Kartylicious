package pt.ua.kartylicious.bookings;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import pt.ua.kartylicious.bookings.port.PaymentMethodSummary;
import pt.ua.kartylicious.bookings.port.PaymentPort;

@Service
public class PaymentMethodService {
  private final PaymentPort paymentPort;

  public PaymentMethodService(PaymentPort paymentPort) {
    this.paymentPort = paymentPort;
  }

  public Optional<PaymentMethodSummary> find(UUID userId) {
    return paymentPort.findPaymentMethod(userId);
  }

  public PaymentPort.SetupSession createSetupSession(UUID userId) {
    return paymentPort.createSetupSession(userId);
  }

  public PaymentMethodSummary confirmSetup(UUID userId, String setupIntentId) {
    return paymentPort
        .completeSetup(userId, setupIntentId)
        .orElseThrow(PaymentMethodValidationException::new);
  }
}
