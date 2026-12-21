package pt.ua.kartylicious.bookings.port;

public enum DepositAuthorizationOutcome {
  AUTHORIZED,
  INSUFFICIENT_FUNDS,
  DECLINED;

  public boolean authorized() {
    return this == AUTHORIZED;
  }
}
