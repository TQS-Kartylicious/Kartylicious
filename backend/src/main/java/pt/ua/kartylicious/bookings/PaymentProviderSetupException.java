package pt.ua.kartylicious.bookings;

public class PaymentProviderSetupException extends RuntimeException {
  public PaymentProviderSetupException(String message, Throwable cause) {
    super(message, cause);
  }
}
