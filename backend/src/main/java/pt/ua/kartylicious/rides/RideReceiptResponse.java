package pt.ua.kartylicious.rides;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RideReceiptResponse(
    UUID id,
    String kartId,
    String hubId,
    String endHubId,
    Instant startedAt,
    Instant endedAt,
    BigDecimal finalCharge,
    RideFare fare,
    String paymentStatus,
    BigDecimal amountPaid) {

  static RideReceiptResponse from(Ride ride) {
    return new RideReceiptResponse(
        ride.id(), ride.kartId(), ride.hubId(), ride.endHubId(), ride.startedAt(), ride.endedAt(),
        ride.finalCharge(), ride.fare(), "PENDING", BigDecimal.ZERO.setScale(2));
  }

  static RideReceiptResponse from(
      Ride ride, pt.ua.kartylicious.payments.persistence.SettlementEntity settlement) {
    return new RideReceiptResponse(
        ride.id(), ride.kartId(), ride.hubId(), ride.endHubId(), ride.startedAt(), ride.endedAt(),
        ride.finalCharge(), ride.fare(), settlement.getStatus().name(), settlement.paid());
  }
}
