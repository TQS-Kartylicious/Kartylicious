package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import pt.ua.kartylicious.config.TechnicalMetricsProperties;
import pt.ua.kartylicious.observability.RollingApiMetrics;
import pt.ua.kartylicious.observability.TelemetryMetricsState;

class TechnicalMetricsServiceTest {
  private static final Instant NOW = Instant.parse("2026-11-20T12:00:00Z");

  @Test
  @Requirement({"KARTY-47", "BR12", "BR14"})
  void returnsBackendFreshnessAndLagAsIndependentSignals() {
    var clock = Clock.fixed(NOW, ZoneOffset.UTC);
    var apiMetrics = mock(RollingApiMetrics.class);
    when(apiMetrics.snapshot(NOW))
        .thenReturn(new RollingApiMetrics.Snapshot(250.0, null, null, 0.0, 1, 0));
    var telemetry = new TelemetryMetricsState();
    telemetry.recordAppliedReceipt(NOW.minusSeconds(5));
    telemetry.recordProcessingLag(Duration.ofSeconds(5));
    var response =
        new TechnicalMetricsService(
                apiMetrics, telemetry, new TechnicalMetricsProperties(), clock)
            .technicalMetrics();

    assertThat(response.bookingApiLatencyP95Millis()).isEqualTo(250.0);
    assertThat(response.hubListApiLatencyP95Millis()).isNull();
    assertThat(response.apiErrorRatePercent()).isEqualTo(0.0);
    assertThat(response.telemetryProcessingLagSeconds()).isEqualTo(5.0);
    assertThat(response.telemetryDelayed()).isFalse();
    assertThat(response.telemetryFreshnessMessage()).isNull();
  }

  @Test
  @Requirement({"KARTY-47", "BR14"})
  void reportsNeverReceivedAndStrictlyOverThresholdStates() {
    var clock = Clock.fixed(NOW, ZoneOffset.UTC);
    var apiMetrics = mock(RollingApiMetrics.class);
    when(apiMetrics.snapshot(NOW))
        .thenReturn(new RollingApiMetrics.Snapshot(null, null, null, null, 0, 0));
    var telemetry = new TelemetryMetricsState();
    var neverReceived =
        new TechnicalMetricsService(
                apiMetrics, telemetry, new TechnicalMetricsProperties(), clock)
            .technicalMetrics();

    assertThat(neverReceived.telemetryFreshnessMessage())
        .isEqualTo("No recent telemetry received.");
    assertThat(neverReceived.telemetryProcessingLagSeconds()).isNull();
    assertThat(neverReceived.telemetryDelayed()).isFalse();

    telemetry.recordAppliedReceipt(NOW.minusSeconds(5).minusNanos(1));
    telemetry.recordProcessingLag(Duration.ofSeconds(5).plusNanos(1));
    var overThreshold =
        new TechnicalMetricsService(
                apiMetrics, telemetry, new TechnicalMetricsProperties(), clock)
            .technicalMetrics();

    assertThat(overThreshold.telemetryFreshnessMessage())
        .isEqualTo("No recent telemetry received.");
    assertThat(overThreshold.telemetryDelayed()).isTrue();
  }
}
