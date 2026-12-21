package pt.ua.kartylicious.bookings;

/**
 * Confirms a browser-completed card setup. Only the provider SetupIntent identifier is sent to the
 * backend; PAN and CVV never leave the browser. The simulator accepts a synthetic token in the same
 * field so automated tests exercise the exact same API shape.
 */
public record PaymentMethodSetupRequest(String setupIntentId) {
  @Override
  public String toString() {
    return "PaymentMethodSetupRequest[setupIntentId=REDACTED]";
  }
}
