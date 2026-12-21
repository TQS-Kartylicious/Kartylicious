package pt.ua.kartylicious.rides;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RideCompletionResponse(
    UUID id,
    String endHubId,
    Instant endedAt,
    String status,
    String kartStatus,
    BigDecimal finalCharge,
    String message,
    RideFare fare,
    String paymentStatus,
    boolean settled,
    String clientSecret) {

  public RideCompletionResponse(
      UUID id,
      String endHubId,
      Instant endedAt,
      String status,
      String kartStatus,
      BigDecimal finalCharge,
      String message,
      RideFare fare) {
    this(id, endHubId, endedAt, status, kartStatus, finalCharge, message, fare,
        "PENDING", false, null);
  }

  public RideCompletionResponse(
      UUID id,
      String endHubId,
      Instant endedAt,
      String status,
      String kartStatus,
      BigDecimal finalCharge,
      String message) {
    this(id, endHubId, endedAt, status, kartStatus, finalCharge, message, null,
        "PENDING", false, null);
  }
}
