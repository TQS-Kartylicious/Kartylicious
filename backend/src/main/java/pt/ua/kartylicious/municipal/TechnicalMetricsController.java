package pt.ua.kartylicious.municipal;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/municipal/technical-metrics")
@PreAuthorize("hasRole('MUNICIPAL_WORKER')")
public class TechnicalMetricsController {
  private final TechnicalMetricsService metrics;

  public TechnicalMetricsController(TechnicalMetricsService metrics) {
    this.metrics = metrics;
  }

  @GetMapping
  public TechnicalMetricsResponse technicalMetrics() {
    return metrics.technicalMetrics();
  }
}
