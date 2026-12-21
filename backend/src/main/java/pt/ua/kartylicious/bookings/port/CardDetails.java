package pt.ua.kartylicious.bookings.port;

/** Transient card details used only for tokenization. Never log or persist this value. */
public record CardDetails(String number, Integer expiryMonth, Integer expiryYear, String cvc) {

  public String digits() {
    return number == null ? "" : number.replace(" ", "");
  }

  @Override
  public String toString() {
    return "CardDetails[redacted]";
  }
}
