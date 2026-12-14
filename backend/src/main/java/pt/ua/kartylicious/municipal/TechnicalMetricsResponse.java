package pt.ua.kartylicious.municipal;

public record TechnicalMetricsResponse(
    Double bookingApiLatencyP95Millis,
    Double hubListApiLatencyP95Millis,
    Double hubDetailApiLatencyP95Millis,
    Double apiErrorRatePercent,
    Double telemetryProcessingLagSeconds,
    boolean telemetryDelayed,
    String telemetryFreshnessMessage) {
  public static final String NO_RECENT_TELEMETRY = "No recent telemetry received.";
}
