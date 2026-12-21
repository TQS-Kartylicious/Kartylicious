package pt.ua.kartylicious.bookings.port;

/** Opaque simulated token and masked card metadata. The token stays internal to the service. */
public record CardTokenizationResult(String token, String brand, String lastFourDigits) {

  @Override
  public String toString() {
    return "CardTokenizationResult[brand=%s, lastFourDigits=%s]".formatted(brand, lastFourDigits);
  }
}
