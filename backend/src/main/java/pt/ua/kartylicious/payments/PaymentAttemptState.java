package pt.ua.kartylicious.payments;

/**
 * Durable booking/start attempt lifecycle. {@code COMPENSATED} is an explicit terminal state: the
 * successful authorization was released and no booking or ride was finalized.
 */
public enum PaymentAttemptState {
  CREATED,
  AUTHORIZATION_PENDING,
  AUTHORIZED,
  REQUIRES_CUSTOMER_ACTION,
  DECLINED,
  RECONCILIATION_REQUIRED,
  FINALIZATION_PENDING,
  FINALIZED,
  COMPENSATION_PENDING,
  COMPENSATED,
  CANCELLATION_PENDING;

  public boolean terminal() {
    return this == DECLINED || this == FINALIZED || this == COMPENSATED;
  }

  public boolean canTransitionTo(PaymentAttemptState next) {
    return switch (this) {
      case CREATED -> next == AUTHORIZATION_PENDING;
      case AUTHORIZATION_PENDING ->
          next == AUTHORIZED
              || next == REQUIRES_CUSTOMER_ACTION
              || next == DECLINED
              || next == RECONCILIATION_REQUIRED;
      case REQUIRES_CUSTOMER_ACTION ->
          next == AUTHORIZED || next == DECLINED || next == RECONCILIATION_REQUIRED;
      case RECONCILIATION_REQUIRED ->
          next == AUTHORIZED || next == DECLINED || next == COMPENSATION_PENDING;
      case AUTHORIZED -> next == FINALIZATION_PENDING;
      case FINALIZATION_PENDING -> next == FINALIZED || next == COMPENSATION_PENDING;
      case COMPENSATION_PENDING -> next == COMPENSATED || next == CANCELLATION_PENDING;
      case CANCELLATION_PENDING ->
          next == COMPENSATED || next == RECONCILIATION_REQUIRED;
      case FINALIZED, DECLINED, COMPENSATED -> false;
    };
  }
}
