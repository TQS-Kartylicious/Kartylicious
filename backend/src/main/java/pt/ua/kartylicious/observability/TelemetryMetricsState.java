package pt.ua.kartylicious.observability;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;
import pt.ua.kartylicious.municipal.TechnicalMetricsResponse;

@Component
public class TelemetryMetricsState {
  private final AtomicReference<Instant> lastAppliedReceipt = new AtomicReference<>();
  private final AtomicReference<Duration> lastProcessingLag = new AtomicReference<>();

  public void recordAppliedReceipt(Instant receivedAt) {
    lastAppliedReceipt.accumulateAndGet(
        receivedAt,
        (current, update) ->
            current == null || update.isAfter(current) ? update : current);
  }

  public void recordProcessingLag(Duration processingLag) {
    lastProcessingLag.set(processingLag);
  }

  public double processingLagSeconds() {
    var processingLag = lastProcessingLag.get();
    return processingLag == null ? Double.NaN : processingLag.toNanos() / 1_000_000_000.0;
  }

  void reset() {
    lastAppliedReceipt.set(null);
    lastProcessingLag.set(null);
  }

  public Snapshot snapshot(Instant now, Duration silenceThreshold, Duration lagThreshold) {
    var receivedAt = lastAppliedReceipt.get();
    var processingLag = lastProcessingLag.get();
    var noRecentTelemetry =
        receivedAt == null
            || Duration.between(receivedAt, now).compareTo(silenceThreshold) > 0;
    var lagSeconds =
        processingLag == null
            ? null
            : processingLag.toNanos() / 1_000_000_000.0;
    var delayed = processingLag != null && processingLag.compareTo(lagThreshold) > 0;
    return new Snapshot(
        receivedAt,
        processingLag,
        lagSeconds,
        delayed,
        noRecentTelemetry ? TechnicalMetricsResponse.NO_RECENT_TELEMETRY : null);
  }

  public record Snapshot(
      Instant lastAppliedReceiptAt,
      Duration lastProcessingLag,
      Double processingLagSeconds,
      boolean delayed,
      String freshnessMessage) {}
}
