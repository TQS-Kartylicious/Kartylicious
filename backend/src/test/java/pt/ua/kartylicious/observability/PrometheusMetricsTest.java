package pt.ua.kartylicious.observability;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PrometheusMetricsTest {
  private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void exportsApiSnapshotsAndLatestTelemetryLagAsGauges() {
    var clock = Clock.fixed(NOW, ZoneOffset.UTC);
    var meters = new SimpleMeterRegistry();
    var apiMetrics = new RollingApiMetrics(clock);
    apiMetrics.recordCompleted(
        NOW,
        RollingApiMetrics.LatencyPopulation.BOOKINGS,
        600.0,
        true,
        500);
    apiMetrics.recordCompleted(
        NOW,
        RollingApiMetrics.LatencyPopulation.HUB_LIST,
        250.0,
        true,
        200);
    apiMetrics.recordCompleted(
        NOW,
        RollingApiMetrics.LatencyPopulation.HUB_DETAIL,
        330.0,
        true,
        200);
    var telemetryMetrics = new TelemetryMetricsState();
    telemetryMetrics.recordProcessingLag(Duration.ofMillis(2400));

    new PrometheusMetrics(meters, apiMetrics, telemetryMetrics, clock);

    assertThat(meters.get("kartylicious.api.booking.latency.p95.milliseconds").gauge().value())
        .isEqualTo(600.0);
    assertThat(meters.get("kartylicious.api.hub.list.latency.p95.milliseconds").gauge().value())
        .isEqualTo(250.0);
    assertThat(meters.get("kartylicious.api.hub.detail.latency.p95.milliseconds").gauge().value())
        .isEqualTo(330.0);
    assertThat(meters.get("kartylicious.api.error.rate.percent").gauge().value())
        .isEqualTo(100.0 / 3.0);
    assertThat(meters.get("kartylicious.telemetry.processing.lag.seconds").gauge().value())
        .isEqualTo(2.4);
  }

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void representsMetricsWithoutSamplesAsNotANumber() {
    var meters = new SimpleMeterRegistry();
    var clock = Clock.fixed(NOW, ZoneOffset.UTC);

    new PrometheusMetrics(
        meters, new RollingApiMetrics(clock), new TelemetryMetricsState(), clock);

    assertThat(meters.get("kartylicious.api.booking.latency.p95.milliseconds").gauge().value())
        .isNaN();
    assertThat(meters.get("kartylicious.telemetry.processing.lag.seconds").gauge().value())
        .isNaN();
  }
}
