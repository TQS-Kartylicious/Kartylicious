package pt.ua.kartylicious.observability;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("e2e")
@RequestMapping("/internal/e2e/technical-metrics")
@PreAuthorize("hasRole('ADMIN')")
public class E2eTechnicalMetricsController {
  private final RollingApiMetrics apiMetrics;
  private final TelemetryMetricsState telemetryMetrics;

  public E2eTechnicalMetricsController(
      RollingApiMetrics apiMetrics, TelemetryMetricsState telemetryMetrics) {
    this.apiMetrics = apiMetrics;
    this.telemetryMetrics = telemetryMetrics;
  }

  @PostMapping("/reset")
  public ResponseEntity<Void> reset() {
    apiMetrics.reset();
    telemetryMetrics.reset();
    return ResponseEntity.noContent().build();
  }
}
