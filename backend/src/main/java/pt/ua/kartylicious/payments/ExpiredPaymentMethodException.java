package pt.ua.kartylicious.payments;

public class ExpiredPaymentMethodException extends RuntimeException {
  public ExpiredPaymentMethodException() {
    super("Your payment method has expired. Update it first.");
  }
}
