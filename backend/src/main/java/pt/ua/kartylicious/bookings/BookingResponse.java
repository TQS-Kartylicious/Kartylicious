package pt.ua.kartylicious.bookings;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BookingResponse(
    UUID id,
    String hubId,
    String kartId,
    Instant startsAt,
    Instant endsAt,
    String status,
    String message,
    BigDecimal projectedCharge) {
  public BookingResponse(
      UUID id, String hubId, String kartId, Instant startsAt, Instant endsAt, String status,
      String message) {
    this(id, hubId, kartId, startsAt, endsAt, status, message, null);
  }
}
