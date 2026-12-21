package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.springframework.stereotype.Component;
import pt.ua.kartylicious.bookings.port.CardDetails;

@Component
public class CardValidator {
  private final Clock clock;

  public CardValidator(Clock clock) {
    this.clock = clock;
  }

  public ValidatedCard validate(CardDetails details) {
    if (details == null) {
      throw new InvalidCardDetailsException();
    }
    var digits = details.digits();
    if (!digits.matches("[0-9]{13,19}") || !passesLuhn(digits)) {
      throw new InvalidCardDetailsException();
    }
    var month = details.expiryMonth();
    var year = details.expiryYear();
    if (month == null || month < 1 || month > 12) {
      throw new InvalidCardDetailsException();
    }
    if (year == null || year < 1000 || year > 9999) {
      throw new InvalidCardDetailsException();
    }
    var currentMonth = YearMonth.now(clock.withZone(ZoneOffset.UTC));
    if (YearMonth.of(year, month).isBefore(currentMonth)) {
      throw new InvalidCardDetailsException();
    }
    var cvc = details.cvc();
    if (cvc == null || !cvc.matches("[0-9]{3,4}")) {
      throw new InvalidCardDetailsException();
    }
    return new ValidatedCard(digits, month, year);
  }

  private boolean passesLuhn(String digits) {
    var sum = 0;
    var doubleDigit = false;
    for (var index = digits.length() - 1; index >= 0; index--) {
      var digit = digits.charAt(index) - '0';
      if (doubleDigit) {
        digit *= 2;
        if (digit > 9) {
          digit -= 9;
        }
      }
      sum += digit;
      doubleDigit = !doubleDigit;
    }
    return sum % 10 == 0;
  }

  record ValidatedCard(String number, int expiryMonth, int expiryYear) {
    @Override
    public String toString() {
      return "ValidatedCard[redacted]";
    }
  }
}
