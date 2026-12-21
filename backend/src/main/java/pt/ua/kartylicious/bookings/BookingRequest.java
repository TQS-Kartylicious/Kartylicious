package pt.ua.kartylicious.bookings;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.kartylicious.payments.DepositAmount;

public record BookingRequest(
    String hubId, String kartId, Instant startsAt, Instant endsAt, BigDecimal depositAmount) {
  public BookingRequest {
    if (depositAmount == null) {
      depositAmount = DepositAmount.DEFAULT;
    }
  }

  public BookingRequest(String hubId, String kartId, Instant startsAt, Instant endsAt) {
    this(hubId, kartId, startsAt, endsAt, DepositAmount.DEFAULT);
  }
}
