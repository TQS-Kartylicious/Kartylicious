package pt.ua.kartylicious.bookings.persistence;

import java.time.Clock;
import java.time.YearMonth;
import java.util.Set;
import java.util.regex.Pattern;
import pt.ua.kartylicious.bookings.PaymentMethodValidationException;
import pt.ua.kartylicious.bookings.port.PaymentCardDetails;
import pt.ua.kartylicious.bookings.port.PaymentMethodSummary;

final class SimulatedCardValidator {
  private static final Pattern DIGITS = Pattern.compile("[0-9]+");
  private static final Pattern CVV = Pattern.compile("[0-9]{3}");
  private static final Set<Integer> VISA_LENGTHS = Set.of(13, 16, 19);

  private SimulatedCardValidator() {}

  static PaymentMethodSummary validate(PaymentCardDetails details, Clock clock) {
    if (details == null
        || details.cardNumber() == null
        || details.cvv() == null
        || details.expirationMonth() == null
        || details.expirationYear() == null) {
      throw new PaymentMethodValidationException();
    }

    var number = details.cardNumber().replace(" ", "").replace("-", "");
    if (!DIGITS.matcher(number).matches() || !CVV.matcher(details.cvv()).matches()) {
      throw new PaymentMethodValidationException();
    }

    var brand = identifyBrand(number);
    if (brand == null || !passesLuhn(number)) {
      throw new PaymentMethodValidationException();
    }

    var month = details.expirationMonth();
    var year = details.expirationYear();
    if (month < 1 || month > 12 || year < 1000 || year > 9999
        || YearMonth.of(year, month).isBefore(YearMonth.now(clock))) {
      throw new PaymentMethodValidationException();
    }

    return new PaymentMethodSummary(
        brand, number.substring(number.length() - 4), month, year);
  }

  private static String identifyBrand(String number) {
    if (number.startsWith("4") && VISA_LENGTHS.contains(number.length())) {
      return "Visa";
    }
    if (number.length() != 16) {
      return null;
    }

    var prefixTwo = Integer.parseInt(number.substring(0, 2));
    if (prefixTwo >= 51 && prefixTwo <= 55) {
      return "Mastercard";
    }
    var prefixFour = Integer.parseInt(number.substring(0, 4));
    if (prefixFour >= 2221 && prefixFour <= 2720) {
      return "Mastercard";
    }
    return null;
  }

  private static boolean passesLuhn(String number) {
    var sum = 0;
    var doubleDigit = false;
    for (var index = number.length() - 1; index >= 0; index--) {
      var digit = number.charAt(index) - '0';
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
}
