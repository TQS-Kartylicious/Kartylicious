package pt.ua.kartylicious.bookings;

public class PaymentMethodValidationException extends RuntimeException {
  public PaymentMethodValidationException() {
    super("Invalid payment method setup.");
  }
}
