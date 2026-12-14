package pt.ua.kartylicious.rides;

import java.math.BigDecimal;

public record RideFare(BigDecimal baseFare, BigDecimal durationCharge, BigDecimal overtimeFee) {
  BigDecimal total() {
    return baseFare.add(durationCharge).add(overtimeFee);
  }
}
