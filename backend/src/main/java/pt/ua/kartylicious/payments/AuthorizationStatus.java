package pt.ua.kartylicious.payments;

public enum AuthorizationStatus {
  PENDING,
  AUTHORIZED,
  REQUIRES_ACTION,
  RELEASED,
  CAPTURED,
  EXPIRED,
  FAILED,
  UNKNOWN;

  public boolean open() {
    return this == PENDING || this == AUTHORIZED || this == REQUIRES_ACTION || this == UNKNOWN;
  }

  public boolean captured() {
    return this == CAPTURED;
  }
}
