package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.UUID;

public record PaymentMethod(
    UUID id,
    UUID accountId,
    String token,
    String brand,
    String lastFourDigits,
    int expiryMonth,
    int expiryYear,
    long version,
    Instant createdAt,
    Instant updatedAt) {

  public boolean expired(Clock clock) {
    var currentMonth = YearMonth.now(clock.withZone(ZoneOffset.UTC));
    return YearMonth.of(expiryYear, expiryMonth).isBefore(currentMonth);
  }

  public String etag() {
    return id + "-" + version;
  }

  @Override
  public String toString() {
    return "PaymentMethod[id=%s, brand=%s, lastFourDigits=%s, expiry=%02d/%d, version=%d]"
        .formatted(id, brand, lastFourDigits, expiryMonth, expiryYear, version);
  }
}
