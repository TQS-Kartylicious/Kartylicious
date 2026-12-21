package pt.ua.kartylicious.rides;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import pt.ua.kartylicious.config.MunicipalRulesProperties;

class FareCalculatorTest {
  @Test
  @Requirement("KARTY-42")
  void quotesRideTimeFromDepositAtCurrentRates() {
    var rules = new MunicipalRulesProperties();
    var calculator = new FareCalculator(rules);

    assertThat(calculator.estimatedMinutes(500)).isEqualTo(16);
  }

  @Test
  @Requirement("KARTY-42")
  void includesOvertimeFeeWhenEstimatingPastRideLimit() {
    var rules = new MunicipalRulesProperties();
    rules.setBaseFare(new BigDecimal("2.00"));
    rules.setPerMinuteRate(new BigDecimal("0.50"));
    rules.setOvertimeFee(new BigDecimal("3.00"));
    var calculator = new FareCalculator(rules);

    assertThat(calculator.estimatedMinutes(500)).isEqualTo(6);
    assertThat(calculator.estimatedMinutes(3325)).isEqualTo(60);
    assertThat(calculator.estimatedMinutes(3550)).isEqualTo(61);
  }
}
