package pt.ua.kartylicious.payments;

public class MissingPaymentMethodException extends RuntimeException {
  public MissingPaymentMethodException() {
    super("Add a payment method first.");
  }
}
