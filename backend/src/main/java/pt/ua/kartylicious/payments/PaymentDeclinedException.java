package pt.ua.kartylicious.payments;

public class PaymentDeclinedException extends RuntimeException {
  public PaymentDeclinedException() {
    super("Update your payment method");
  }
}
