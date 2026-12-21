package pt.ua.kartylicious.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class DepositAmountTest {
  @Test
  @Requirement("KARTY-42")
  void acceptsMinimumDepositAndConvertsToMinorUnits() {
    assertThat(DepositAmount.toMinorUnits(new BigDecimal("5.00"))).isEqualTo(500L);
  }

  @Test
  @Requirement("KARTY-42")
  void acceptsAmountsWithCentPrecision() {
    assertThat(DepositAmount.toMinorUnits(new BigDecimal("8.75"))).isEqualTo(875L);
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsAmountsBelowMinimum() {
    assertThatThrownBy(() -> DepositAmount.toMinorUnits(new BigDecimal("4.99")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The minimum deposit is €5.00.");
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsFractionsOfACent() {
    assertThatThrownBy(() -> DepositAmount.toMinorUnits(new BigDecimal("5.001")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Deposit amount must be a valid amount with at most two decimal places.");
  }
}
