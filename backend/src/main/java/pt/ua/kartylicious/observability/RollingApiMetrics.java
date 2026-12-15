package pt.ua.kartylicious.observability;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.PriorityQueue;
import java.util.TreeMap;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.stereotype.Component;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;

@Component
public class RollingApiMetrics implements ObservationHandler<ServerRequestObservationContext> {
  private static final Duration WINDOW = Duration.ofMinutes(5);
  private static final String EXPECTED_TECHNICAL_METRICS_PATH =
      "/api/municipal/technical-metrics";
  private static final Object START_NANOS = new Object();

  private final Clock clock;
  private final PriorityQueue<CompletedRequest> requests =
      new PriorityQueue<>(Comparator.comparing(CompletedRequest::completedAt));
  private final EnumMap<LatencyPopulation, TreeMap<Double, Integer>> latencySamples =
      new EnumMap<>(LatencyPopulation.class);
  private long eligibleRequests;
  private long serverErrors;

  public RollingApiMetrics(Clock clock) {
    this.clock = clock;
    for (var population : LatencyPopulation.values()) {
      latencySamples.put(population, new TreeMap<>());
    }
  }

  @Override
  public boolean supportsContext(Observation.Context context) {
    return context instanceof ServerRequestObservationContext;
  }

  @Override
  public void onStart(ServerRequestObservationContext context) {
    context.put(START_NANOS, System.nanoTime());
  }

  @Override
  public void onStop(ServerRequestObservationContext context) {
    var startedAtNanos = context.<Long>getRequired(START_NANOS);
    var elapsedNanos = System.nanoTime() - startedAtNanos;
    var request = context.getCarrier();
    var pathPattern = context.getPathPattern();
    var population = populationFor(request.getMethod(), pathPattern);
    var expectedRejection = ExpectedBusinessRejection.isMarked(request);
    var isBusinessApiRequest =
        request.getRequestURI().startsWith("/api/")
            && !EXPECTED_TECHNICAL_METRICS_PATH.equals(request.getRequestURI());

    recordCompleted(
        clock.instant(),
        population,
        Duration.ofNanos(elapsedNanos).toNanos() / 1_000_000.0,
        isBusinessApiRequest && !expectedRejection,
        context.getResponse().getStatus());
  }

  synchronized void recordCompleted(
      Instant completedAt,
      LatencyPopulation population,
      double durationMillis,
      boolean eligibleForErrorRate,
      int status) {
    purge(completedAt.minus(WINDOW));
    if (population == null && !eligibleForErrorRate) {
      return;
    }

    var serverError = status >= 500 && status <= 599;
    requests.add(
        new CompletedRequest(
            completedAt, population, durationMillis, eligibleForErrorRate, serverError));
    if (population != null) {
      addLatencySample(population, durationMillis);
    }
    if (eligibleForErrorRate) {
      eligibleRequests++;
      if (serverError) {
        serverErrors++;
      }
    }
  }

  public synchronized Snapshot snapshot(Instant now) {
    purge(now.minus(WINDOW));
    return new Snapshot(
        percentile95(LatencyPopulation.BOOKINGS),
        percentile95(LatencyPopulation.HUB_LIST),
        percentile95(LatencyPopulation.HUB_DETAIL),
        eligibleRequests == 0 ? null : (double) serverErrors * 100.0 / eligibleRequests,
        eligibleRequests,
        serverErrors);
  }

  synchronized void reset() {
    requests.clear();
    latencySamples.values().forEach(TreeMap::clear);
    eligibleRequests = 0;
    serverErrors = 0;
  }

  private void purge(Instant windowStartInclusive) {
    while (!requests.isEmpty()
        && requests.peek().completedAt().isBefore(windowStartInclusive)) {
      var expired = requests.remove();
      if (expired.population() != null) {
        removeLatencySample(expired.population(), expired.durationMillis());
      }
      if (expired.eligibleForErrorRate()) {
        eligibleRequests--;
        if (expired.serverError()) {
          serverErrors--;
        }
      }
    }
  }

  private void addLatencySample(LatencyPopulation population, double durationMillis) {
    latencySamples.get(population).merge(durationMillis, 1, Integer::sum);
  }

  private void removeLatencySample(LatencyPopulation population, double durationMillis) {
    var samples = latencySamples.get(population);
    var count = samples.get(durationMillis);
    if (count == 1) {
      samples.remove(durationMillis);
    } else {
      samples.put(durationMillis, count - 1);
    }
  }

  private Double percentile95(LatencyPopulation population) {
    var samples = latencySamples.get(population);
    var count = samples.values().stream().mapToInt(Integer::intValue).sum();
    if (count == 0) {
      return null;
    }
    if (count == 1) {
      return samples.firstKey();
    }

    var position = 0.95 * (count - 1);
    var lowerIndex = (int) Math.floor(position);
    var upperIndex = (int) Math.ceil(position);
    var fraction = position - lowerIndex;
    var lowerValue = valueAt(samples, lowerIndex);
    var upperValue = valueAt(samples, upperIndex);
    return lowerValue + (upperValue - lowerValue) * fraction;
  }

  private double valueAt(TreeMap<Double, Integer> samples, int index) {
    var remaining = index;
    for (var sample : samples.entrySet()) {
      if (remaining < sample.getValue()) {
        return sample.getKey();
      }
      remaining -= sample.getValue();
    }
    throw new IllegalStateException("Latency sample rank is outside the rolling window");
  }

  private LatencyPopulation populationFor(String method, String pathPattern) {
    if ("POST".equals(method) && "/api/bookings".equals(pathPattern)) {
      return LatencyPopulation.BOOKINGS;
    }
    if ("GET".equals(method) && "/api/hubs".equals(pathPattern)) {
      return LatencyPopulation.HUB_LIST;
    }
    if ("GET".equals(method) && "/api/hubs/{hubId}".equals(pathPattern)) {
      return LatencyPopulation.HUB_DETAIL;
    }
    return null;
  }

  enum LatencyPopulation {
    BOOKINGS,
    HUB_LIST,
    HUB_DETAIL
  }

  public record Snapshot(
      Double bookingP95Millis,
      Double hubListP95Millis,
      Double hubDetailP95Millis,
      Double errorRatePercent,
      long eligibleRequests,
      long serverErrors) {}

  private record CompletedRequest(
      Instant completedAt,
      LatencyPopulation population,
      double durationMillis,
      boolean eligibleForErrorRate,
      boolean serverError) {}
}
