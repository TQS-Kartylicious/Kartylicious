package pt.ua.kartylicious.payments;

import pt.ua.kartylicious.bookings.port.CardDetails;

public record PaymentMethodRequest(
    String number, Integer expiryMonth, Integer expiryYear, String cvc) {

  public CardDetails toCardDetails() {
    return new CardDetails(number, expiryMonth, expiryYear, cvc);
  }

  @Override
  public String toString() {
    return "PaymentMethodRequest[redacted]";
  }
}
