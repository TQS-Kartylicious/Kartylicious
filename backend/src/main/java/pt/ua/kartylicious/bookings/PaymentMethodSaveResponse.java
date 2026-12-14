package pt.ua.kartylicious.bookings;

import pt.ua.kartylicious.bookings.port.PaymentMethodSummary;

public record PaymentMethodSaveResponse(
    String message,
    String brand,
    String lastFour,
    int expirationMonth,
    int expirationYear) {

  static PaymentMethodSaveResponse saved(PaymentMethodSummary summary) {
    return new PaymentMethodSaveResponse(
        "Payment method saved.",
        summary.brand(),
        summary.lastFour(),
        summary.expirationMonth(),
        summary.expirationYear());
  }
}
