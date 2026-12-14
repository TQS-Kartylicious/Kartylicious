package pt.ua.kartylicious.municipal;

import java.time.Clock;
import org.springframework.stereotype.Service;
import pt.ua.kartylicious.config.TechnicalMetricsProperties;
import pt.ua.kartylicious.observability.RollingApiMetrics;
import pt.ua.kartylicious.observability.TelemetryMetricsState;

@Service
public class TechnicalMetricsService {
  private final RollingApiMetrics apiMetrics;
  private final TelemetryMetricsState telemetryMetrics;
  private final TechnicalMetricsProperties properties;
  private final Clock clock;

  public TechnicalMetricsService(
      RollingApiMetrics apiMetrics,
      TelemetryMetricsState telemetryMetrics,
      TechnicalMetricsProperties properties,
      Clock clock) {
    this.apiMetrics = apiMetrics;
    this.telemetryMetrics = telemetryMetrics;
    this.properties = properties;
    this.clock = clock;
  }

  public TechnicalMetricsResponse technicalMetrics() {
    var now = clock.instant();
    var api = apiMetrics.snapshot(now);
    var telemetry =
        telemetryMetrics.snapshot(
            now,
            properties.getTelemetrySilenceThreshold(),
            properties.getProcessingLagThreshold());
    return new TechnicalMetricsResponse(
        api.bookingP95Millis(),
        api.hubListP95Millis(),
        api.hubDetailP95Millis(),
        api.errorRatePercent(),
        telemetry.processingLagSeconds(),
        telemetry.delayed(),
        telemetry.freshnessMessage());
  }
}
