package pt.ua.kartylicious.rides;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RideResponse(
    UUID id,
    String hubId,
    String kartId,
    Instant startedAt,
    String status,
    String message,
    BigDecimal estimatedCharge) {
  public RideResponse(
      UUID id, String hubId, String kartId, Instant startedAt, String status, String message) {
    this(id, hubId, kartId, startedAt, status, message, null);
  }
}
