package pt.ua.kartylicious.bookings.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import pt.ua.kartylicious.bookings.PaymentMethodValidationException;
import pt.ua.kartylicious.bookings.port.PaymentCardDetails;

class SimulatedCardValidatorTest {
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);

  @Test
  @Requirement("KARTY-42")
  void acceptsVisaAtEachSupportedLengthAndNormalizesSpacesAndHyphens() {
    for (var length : new int[] {13, 16, 19}) {
      var number = validNumber("4", length);
      var formatted = number.substring(0, 4) + " " + number.substring(4, 8)
          + "-" + number.substring(8);

      var summary =
          SimulatedCardValidator.validate(new PaymentCardDetails(formatted, 12, 2026, "123"), CLOCK);

      assertThat(summary.brand()).isEqualTo("Visa");
      assertThat(summary.lastFour()).isEqualTo(number.substring(number.length() - 4));
    }
  }

  @Test
  @Requirement("KARTY-42")
  void acceptsMastercardAtBothSupportedPrefixRanges() {
    for (var prefix : new String[] {"51", "55", "2221", "2720"}) {
      var summary =
          SimulatedCardValidator.validate(
              new PaymentCardDetails(validNumber(prefix, 16), 1, 2027, "321"), CLOCK);

      assertThat(summary.brand()).isEqualTo("Mastercard");
    }
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsUnsupportedBrandsAndMastercardPrefixBoundaries() {
    for (var prefix : new String[] {"3", "50", "56", "2220", "2721"}) {
      var length = prefix.length() == 1 ? 16 : 16;
      assertInvalid(validNumber(prefix, length), 12, 2027, "123");
    }
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsWrongPanLengthsAndLuhnFailures() {
    assertInvalid(validNumber("4", 15), 12, 2027, "123");
    assertInvalid(validNumber("51", 15), 12, 2027, "123");

    var valid = validNumber("4", 16);
    var invalid = valid.substring(0, 15) + (valid.endsWith("0") ? "1" : "0");
    assertInvalid(invalid, 12, 2027, "123");
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsInvalidCharactersAndCvvFormats() {
    var valid = validNumber("4", 16);
    assertInvalid(valid.substring(0, 4) + "x" + valid.substring(5), 12, 2027, "123");
    assertInvalid(valid, 12, 2027, "12");
    assertInvalid(valid, 12, 2027, "1234");
    assertInvalid(valid, 12, 2027, "12x");
  }

  @Test
  @Requirement("KARTY-42")
  void acceptsCurrentExpiryMonthAndRejectsAnExpiredMonth() {
    SimulatedCardValidator.validate(
        new PaymentCardDetails(validNumber("4", 16), 12, 2026, "123"), CLOCK);

    assertInvalid(validNumber("4", 16), 11, 2026, "123");
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsMissingOrOutOfRangeFieldsWithoutEchoingCardData() {
    assertThatThrownBy(
            () -> SimulatedCardValidator.validate(
                new PaymentCardDetails("4111111111111111", null, 2027, "123"), CLOCK))
        .isInstanceOf(PaymentMethodValidationException.class)
        .hasMessage("Invalid card details");
    assertInvalid(validNumber("4", 16), 13, 2027, "123");
    assertInvalid(validNumber("4", 16), 1, 99999, "123");
  }

  private static void assertInvalid(String number, int month, int year, String cvv) {
    assertThatThrownBy(
            () -> SimulatedCardValidator.validate(
                new PaymentCardDetails(number, month, year, cvv), CLOCK))
        .isInstanceOf(PaymentMethodValidationException.class)
        .hasMessage("Invalid card details");
  }

  private static String validNumber(String prefix, int length) {
    var body = prefix + "7".repeat(length - prefix.length() - 1);
    for (var checkDigit = 0; checkDigit <= 9; checkDigit++) {
      var candidate = body + checkDigit;
      if (passesLuhn(candidate)) {
        return candidate;
      }
    }
    throw new IllegalStateException("Could not generate synthetic Luhn-valid number.");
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
