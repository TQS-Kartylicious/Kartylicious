package pt.ua.kartylicious.rides;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import org.springframework.stereotype.Component;
import pt.ua.kartylicious.config.MunicipalRulesProperties;

@Component
public class FareCalculator {
  private final MunicipalRulesProperties rules;

  public FareCalculator(MunicipalRulesProperties rules) {
    this.rules = rules;
  }

  RideFare calculate(Duration duration, boolean overtime) {
    var elapsedMinutes = BigDecimal.valueOf(duration.toMillis())
        .divide(BigDecimal.valueOf(60_000), 8, RoundingMode.HALF_UP);
    var baseFare = rules.getBaseFare();
    var subtotal = baseFare.add(rules.getPerMinuteRate().multiply(elapsedMinutes));
    var total = overtime ? subtotal.add(rules.getOvertimeFee()) : subtotal;

    // Differences between rounded subtotals reconcile every line with the captured total.
    var chargedBase = roundToCents(baseFare);
    var chargedSubtotal = roundToCents(subtotal);
    return new RideFare(
        chargedBase, chargedSubtotal.subtract(chargedBase),
        roundToCents(total).subtract(chargedSubtotal));
  }

  public BigDecimal projectedCharge(Duration reservedDuration) {
    return calculate(reservedDuration, false).total();
  }

  private BigDecimal roundToCents(BigDecimal amount) {
    return amount.setScale(2, RoundingMode.HALF_UP);
  }
}
