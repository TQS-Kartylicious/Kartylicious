package pt.ua.kartylicious.payments.port;

public class PaymentMethodConflictException extends RuntimeException {
  public PaymentMethodConflictException() {
    super("The payment method was modified concurrently.");
  }
}
