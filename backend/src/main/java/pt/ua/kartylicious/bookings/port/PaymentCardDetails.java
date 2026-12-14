package pt.ua.kartylicious.bookings.port;

public final class PaymentCardDetails {
  private final String cardNumber;
  private final Integer expirationMonth;
  private final Integer expirationYear;
  private final String cvv;

  public PaymentCardDetails(
      String cardNumber, Integer expirationMonth, Integer expirationYear, String cvv) {
    this.cardNumber = cardNumber;
    this.expirationMonth = expirationMonth;
    this.expirationYear = expirationYear;
    this.cvv = cvv;
  }

  public String cardNumber() {
    return cardNumber;
  }

  public Integer expirationMonth() {
    return expirationMonth;
  }

  public Integer expirationYear() {
    return expirationYear;
  }

  public String cvv() {
    return cvv;
  }

  @Override
  public String toString() {
    return "PaymentCardDetails[cardNumber=REDACTED, expirationMonth="
        + expirationMonth
        + ", expirationYear="
        + expirationYear
        + ", cvv=REDACTED]";
  }
}
