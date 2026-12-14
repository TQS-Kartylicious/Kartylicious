package pt.ua.kartylicious.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "municipal.technical-metrics")
public class TechnicalMetricsProperties {
  @NotNull private Duration processingLagThreshold = Duration.ofSeconds(5);
  @NotNull private Duration telemetrySilenceThreshold = Duration.ofSeconds(5);

  @AssertTrue
  public boolean isProcessingLagThresholdPositive() {
    return processingLagThreshold == null
        || (!processingLagThreshold.isNegative() && !processingLagThreshold.isZero());
  }

  @AssertTrue
  public boolean isTelemetrySilenceThresholdPositive() {
    return telemetrySilenceThreshold == null
        || (!telemetrySilenceThreshold.isNegative() && !telemetrySilenceThreshold.isZero());
  }

  public Duration getProcessingLagThreshold() {
    return processingLagThreshold;
  }

  public void setProcessingLagThreshold(Duration processingLagThreshold) {
    this.processingLagThreshold = processingLagThreshold;
  }

  public Duration getTelemetrySilenceThreshold() {
    return telemetrySilenceThreshold;
  }

  public void setTelemetrySilenceThreshold(Duration telemetrySilenceThreshold) {
    this.telemetrySilenceThreshold = telemetrySilenceThreshold;
  }
}
