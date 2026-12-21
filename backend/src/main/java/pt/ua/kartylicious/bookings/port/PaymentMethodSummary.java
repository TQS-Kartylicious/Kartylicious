package pt.ua.kartylicious.bookings.port;

public record PaymentMethodSummary(
    String provider, String brand, String lastFour, int expirationMonth, int expirationYear) {

  public PaymentMethodSummary(
      String brand, String lastFour, int expirationMonth, int expirationYear) {
    this(null, brand, lastFour, expirationMonth, expirationYear);
  }
}
