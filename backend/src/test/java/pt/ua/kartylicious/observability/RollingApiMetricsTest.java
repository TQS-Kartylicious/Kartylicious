package pt.ua.kartylicious.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class RollingApiMetricsTest {
  private static final Instant NOW = Instant.parse("2026-11-20T12:00:00Z");

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void returnsAbsentMetricsForAnEmptyWindow() {
    var metrics = new RollingApiMetrics(Clock.fixed(NOW, ZoneOffset.UTC));

    var snapshot = metrics.snapshot(NOW);

    assertThat(snapshot.bookingP95Millis()).isNull();
    assertThat(snapshot.hubListP95Millis()).isNull();
    assertThat(snapshot.hubDetailP95Millis()).isNull();
    assertThat(snapshot.errorRatePercent()).isNull();
  }

  @Test
  @Requirement("KARTY-47")
  void calculatesP95UsingTheK6LinearInterpolationConvention() {
    var oneSample = new RollingApiMetrics(Clock.fixed(NOW, ZoneOffset.UTC));
    record(oneSample, RollingApiMetrics.LatencyPopulation.BOOKINGS, List.of(7.5));
    assertThat(oneSample.snapshot(NOW).bookingP95Millis()).isEqualTo(7.5);

    var twoSamples = new RollingApiMetrics(Clock.fixed(NOW, ZoneOffset.UTC));
    record(twoSamples, RollingApiMetrics.LatencyPopulation.BOOKINGS, List.of(5.0, 10.0));
    assertThat(twoSamples.snapshot(NOW).bookingP95Millis()).isEqualTo(9.75);

    var fourSamples = new RollingApiMetrics(Clock.fixed(NOW, ZoneOffset.UTC));
    record(
        fourSamples,
        RollingApiMetrics.LatencyPopulation.HUB_LIST,
        List.of(0.0, 10.0, 20.0, 100.0));
    assertThat(fourSamples.snapshot(NOW).hubListP95Millis()).isCloseTo(88.0, within(1.0e-9));

    var upstreamVector = new RollingApiMetrics(Clock.fixed(NOW, ZoneOffset.UTC));
    record(
        upstreamVector,
        RollingApiMetrics.LatencyPopulation.HUB_DETAIL,
        List.of(0.0, 100.0, 30.0, 80.0, 70.0, 60.0, 50.0, 40.0, 90.0, 20.0));
    assertThat(upstreamVector.snapshot(NOW).hubDetailP95Millis())
        .isCloseTo(95.5, within(1.0e-9));
  }

  @Test
  @Requirement("KARTY-47")
  void keepsLatencyPopulationsSeparateAndIncludesTheExactWindowBoundary() {
    var metrics = new RollingApiMetrics(Clock.fixed(NOW, ZoneOffset.UTC));
    metrics.recordCompleted(
        NOW.minus(Duration.ofMinutes(5)).minusNanos(1),
        RollingApiMetrics.LatencyPopulation.BOOKINGS,
        1.0,
        true,
        200);
    metrics.recordCompleted(
        NOW.minus(Duration.ofMinutes(5)),
        RollingApiMetrics.LatencyPopulation.HUB_LIST,
        40.0,
        true,
        200);
    metrics.recordCompleted(
        NOW,
        RollingApiMetrics.LatencyPopulation.BOOKINGS,
        80.0,
        true,
        200);

    var snapshot = metrics.snapshot(NOW);

    assertThat(snapshot.bookingP95Millis()).isEqualTo(80.0);
    assertThat(snapshot.hubListP95Millis()).isEqualTo(40.0);
    assertThat(snapshot.hubDetailP95Millis()).isNull();
  }

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void countsOnlyEligibleRequestsAndCalculatesFiveHundredRate() {
    var metrics = new RollingApiMetrics(Clock.fixed(NOW, ZoneOffset.UTC));
    metrics.recordCompleted(NOW, null, 0.0, true, 200);
    metrics.recordCompleted(NOW, null, 0.0, true, 401);
    metrics.recordCompleted(NOW, null, 0.0, true, 409);
    metrics.recordCompleted(NOW, null, 0.0, true, 503);
    metrics.recordCompleted(NOW, null, 0.0, false, 409);

    var snapshot = metrics.snapshot(NOW);

    assertThat(snapshot.eligibleRequests()).isEqualTo(4);
    assertThat(snapshot.serverErrors()).isEqualTo(1);
    assertThat(snapshot.errorRatePercent()).isEqualTo(25.0);
  }

  private void record(
      RollingApiMetrics metrics,
      RollingApiMetrics.LatencyPopulation population,
      List<Double> values) {
    for (var value : values) {
      metrics.recordCompleted(NOW, population, value, false, 200);
    }
  }
}
