package pt.ua.kartylicious.hubs;

public class UnknownKartTelemetryException extends IllegalArgumentException {
  private final String kartId;

  public UnknownKartTelemetryException(String kartId) {
    super("Unknown observed kart");
    this.kartId = kartId;
  }

  public String kartId() {
    return kartId;
  }
}
