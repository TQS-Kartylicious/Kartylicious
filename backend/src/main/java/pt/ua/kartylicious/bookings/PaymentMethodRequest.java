package pt.ua.kartylicious.bookings;

import pt.ua.kartylicious.bookings.port.PaymentCardDetails;

public record PaymentMethodRequest(
    String cardNumber, Integer expirationMonth, Integer expirationYear, String cvv) {

  PaymentCardDetails toCardDetails() {
    return new PaymentCardDetails(cardNumber, expirationMonth, expirationYear, cvv);
  }

  @Override
  public String toString() {
    return "PaymentMethodRequest[cardNumber=REDACTED, expirationMonth="
        + expirationMonth
        + ", expirationYear="
        + expirationYear
        + ", cvv=REDACTED]";
  }
}
