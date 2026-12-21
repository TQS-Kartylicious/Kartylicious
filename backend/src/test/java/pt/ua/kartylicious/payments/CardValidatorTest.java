package pt.ua.kartylicious.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import pt.ua.kartylicious.bookings.port.CardDetails;

class CardValidatorTest {
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);

  private final CardValidator validator = new CardValidator(CLOCK);

  @ParameterizedTest
  @Requirement("KARTY-42")
  @ValueSource(
      strings = {
        "4242424242424242",
        "5555555555554444",
        "4000000000009995",
        "4000000000000051"
      })
  void acceptsTheDocumentedSyntheticCards(String number) {
    var validated = validator.validate(new CardDetails(number, 12, 2026, "123"));

    assertThat(validated.number()).isEqualTo(number);
  }

  @Test
  @Requirement("KARTY-42")
  void acceptsGroupedNumberWithSpaces() {
    var validated = validator.validate(new CardDetails("4242 4242 4242 4242", 1, 2027, "1234"));

    assertThat(validated.number()).isEqualTo("4242424242424242");
  }

  @ParameterizedTest
  @Requirement("KARTY-42")
  @ValueSource(strings = {"4242424242424241", "4242abc4242424242", ""})
  void rejectsInvalidChecksumOrNonNumericNumber(String number) {
    assertThatThrownBy(() -> validator.validate(new CardDetails(number, 12, 2026, "123")))
        .isInstanceOf(InvalidCardDetailsException.class)
        .hasMessage("Invalid card details");
  }

  @ParameterizedTest
  @Requirement("KARTY-42")
  @CsvSource(
      value = {
        "400000000002, false",
        "4000000000006, true",
        "400000000000000002, true",
        "4000000000000000006, true",
        "40000000000000000002, false"
      })
  void enforcesTheThirteenToNineteenDigitBoundary(String number, boolean accepted) {
    var details = new CardDetails(number, 12, 2026, "123");
    if (accepted) {
      assertThat(validator.validate(details).number()).isEqualTo(number);
    } else {
      assertThatThrownBy(() -> validator.validate(details))
          .isInstanceOf(InvalidCardDetailsException.class);
    }
  }

  @ParameterizedTest
  @Requirement("KARTY-42")
  @ValueSource(ints = {-1, 0, 13, 14})
  void rejectsMonthsOutsideOneToTwelve(int month) {
    assertThatThrownBy(
            () -> validator.validate(new CardDetails("4242424242424242", month, 2027, "123")))
        .isInstanceOf(InvalidCardDetailsException.class);
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsThePreviousMonthAndAcceptsCurrentAndNextMonth() {
    assertThatThrownBy(
            () -> validator.validate(new CardDetails("4242424242424242", 11, 2026, "123")))
        .isInstanceOf(InvalidCardDetailsException.class);
    assertThat(validator.validate(new CardDetails("4242424242424242", 12, 2026, "123")))
        .isNotNull();
    assertThat(validator.validate(new CardDetails("4242424242424242", 1, 2027, "123")))
        .isNotNull();
  }

  @Test
  @Requirement("KARTY-42")
  void validatesExpiryAgainstTheCurrentMonthInUtc() {
    var endOfYearUtc =
        new CardValidator(
            Clock.fixed(Instant.parse("2026-12-31T23:59:59Z"), ZoneOffset.UTC));

    assertThat(endOfYearUtc.validate(new CardDetails("4242424242424242", 12, 2026, "123")))
        .isNotNull();
    assertThatThrownBy(
            () -> endOfYearUtc.validate(new CardDetails("4242424242424242", 11, 2026, "123")))
        .isInstanceOf(InvalidCardDetailsException.class);
    assertThat(endOfYearUtc.validate(new CardDetails("4242424242424242", 1, 2027, "123")))
        .isNotNull();
  }

  @Test
  @Requirement("KARTY-42")
  void enforcesTheFourDigitExpiryYearBoundary() {
    var year1000 =
        new CardValidator(
            Clock.fixed(Instant.parse("1000-12-21T10:00:00Z"), ZoneOffset.UTC));

    assertThat(year1000.validate(new CardDetails("4242424242424242", 12, 1000, "123")))
        .isNotNull();
    assertThatThrownBy(
            () -> year1000.validate(new CardDetails("4242424242424242", 12, 999, "123")))
        .isInstanceOf(InvalidCardDetailsException.class);
    assertThat(validator.validate(new CardDetails("4242424242424242", 12, 9999, "123")))
        .isNotNull();
    assertThatThrownBy(
            () -> validator.validate(new CardDetails("4242424242424242", 12, 10000, "123")))
        .isInstanceOf(InvalidCardDetailsException.class);
  }

  @ParameterizedTest
  @Requirement("KARTY-42")
  @ValueSource(strings = {"", "12", "12345", "12a", "12 3"})
  void rejectsInvalidCvc(String cvc) {
    assertThatThrownBy(
            () -> validator.validate(new CardDetails("4242424242424242", 12, 2027, cvc)))
        .isInstanceOf(InvalidCardDetailsException.class);
  }

  @ParameterizedTest
  @Requirement("KARTY-42")
  @ValueSource(strings = {"123", "1234"})
  void acceptsThreeOrFourDigitCvc(String cvc) {
    assertThat(validator.validate(new CardDetails("4242424242424242", 12, 2027, cvc))).isNotNull();
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsMissingFields() {
    assertThatThrownBy(() -> validator.validate(null))
        .isInstanceOf(InvalidCardDetailsException.class);
    assertThatThrownBy(
            () -> validator.validate(new CardDetails(null, 12, 2027, "123")))
        .isInstanceOf(InvalidCardDetailsException.class);
    assertThatThrownBy(
            () -> validator.validate(new CardDetails("4242424242424242", null, 2027, "123")))
        .isInstanceOf(InvalidCardDetailsException.class);
    assertThatThrownBy(
            () -> validator.validate(new CardDetails("4242424242424242", 12, null, "123")))
        .isInstanceOf(InvalidCardDetailsException.class);
    assertThatThrownBy(
            () -> validator.validate(new CardDetails("4242424242424242", 12, 2027, null)))
        .isInstanceOf(InvalidCardDetailsException.class);
  }
}
