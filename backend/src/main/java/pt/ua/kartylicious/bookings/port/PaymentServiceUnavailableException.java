package pt.ua.kartylicious.bookings.port;

public class PaymentServiceUnavailableException extends RuntimeException {
  public PaymentServiceUnavailableException() {
    super("Payment service unavailable. Please try again later.");
  }

  public PaymentServiceUnavailableException(Throwable cause) {
    super("Payment service unavailable. Please try again later.", cause);
  }
}
