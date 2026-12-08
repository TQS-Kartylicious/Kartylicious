package pt.ua.kartylicious.hubs;

public record Kart(
    String id,
    String name,
    int batteryLevel,
    KartStatus status,
    boolean active,
    boolean criticalFault,
    boolean locked,
    String reportedHubId,
    boolean reservable) {

  public Kart(
      String id,
      String name,
      int batteryLevel,
      KartStatus status,
      boolean active,
      boolean criticalFault,
      boolean locked,
      String reportedHubId) {
    this(
        id,
        name,
        batteryLevel,
        status,
        active,
        criticalFault,
        locked,
        reportedHubId,
        active
            && !criticalFault
            && batteryLevel >= 20
            && (status == KartStatus.AVAILABLE || status == KartStatus.RESERVED));
  }

  public Kart(
      String id,
      String name,
      int batteryLevel,
      KartStatus status,
      boolean active,
      boolean criticalFault) {
    this(id, name, batteryLevel, status, active, criticalFault, true, null);
  }
}
