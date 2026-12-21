package pt.ua.kartylicious.rides;

import java.math.BigDecimal;
import java.util.UUID;
import pt.ua.kartylicious.payments.DepositAmount;

public record RideRequest(
    String hubId, String kartId, UUID bookingId, BigDecimal depositAmount) {
  public RideRequest {
    if (depositAmount == null) {
      depositAmount = DepositAmount.DEFAULT;
    }
  }

  public RideRequest(String hubId, String kartId) {
    this(hubId, kartId, null, DepositAmount.DEFAULT);
  }

  public RideRequest(String hubId, String kartId, UUID bookingId) {
    this(hubId, kartId, bookingId, DepositAmount.DEFAULT);
  }
}
