package pt.ua.kartylicious.hubs;

public record TelemetryRecordResult(boolean readingApplied, boolean newCriticalFaultOpened) {
  public static TelemetryRecordResult notApplied() {
    return new TelemetryRecordResult(false, false);
  }
}
