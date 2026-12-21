package pt.ua.kartylicious.payments;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Validates deposit amounts selected by riders. */
public final class DepositAmount {
  public static final long MINIMUM_MINOR = 500;
  public static final long DEFAULT_MINOR = 2000;
  public static final BigDecimal DEFAULT = new BigDecimal("20.00");

  private DepositAmount() {}

  public static long toMinorUnits(BigDecimal amount) {
    if (amount == null) {
      throw new IllegalArgumentException("Choose a deposit amount of at least €5.00.");
    }
    try {
      var minor = amount.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
      if (minor < MINIMUM_MINOR) {
        throw new IllegalArgumentException("The minimum deposit is €5.00.");
      }
      return minor;
    } catch (ArithmeticException exception) {
      throw new IllegalArgumentException(
          "Deposit amount must be a valid amount with at most two decimal places.", exception);
    }
  }
}
