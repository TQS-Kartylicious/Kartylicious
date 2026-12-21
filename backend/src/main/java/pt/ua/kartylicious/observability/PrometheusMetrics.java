package pt.ua.kartylicious.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.stereotype.Component;

@Component
public class PrometheusMetrics {
  public PrometheusMetrics(
      MeterRegistry meters,
      RollingApiMetrics apiMetrics,
      TelemetryMetricsState telemetryMetrics,
      Clock clock) {
    Gauge.builder(
            "kartylicious.api.booking.latency.p95.milliseconds",
            apiMetrics,
            metrics -> metricValue(metrics.snapshot(clock.instant()).bookingP95Millis()))
        .description("95th percentile booking API latency over the rolling five-minute window")
        .register(meters);
    Gauge.builder(
            "kartylicious.api.hub.list.latency.p95.milliseconds",
            apiMetrics,
            metrics -> metricValue(metrics.snapshot(clock.instant()).hubListP95Millis()))
        .description("95th percentile hub-list API latency over the rolling five-minute window")
        .register(meters);
    Gauge.builder(
            "kartylicious.api.hub.detail.latency.p95.milliseconds",
            apiMetrics,
            metrics -> metricValue(metrics.snapshot(clock.instant()).hubDetailP95Millis()))
        .description("95th percentile hub-detail API latency over the rolling five-minute window")
        .register(meters);
    Gauge.builder(
            "kartylicious.api.error.rate.percent",
            apiMetrics,
            metrics -> metricValue(metrics.snapshot(clock.instant()).errorRatePercent()))
        .description("Percentage of business API requests returning 5xx over five minutes")
        .register(meters);
    Gauge.builder(
            "kartylicious.telemetry.processing.lag.seconds",
            telemetryMetrics,
            TelemetryMetricsState::processingLagSeconds)
        .description("Most recently observed fleet telemetry processing lag in seconds")
        .register(meters);
  }

  private static double metricValue(Double value) {
    return value == null ? Double.NaN : value;
  }
}
