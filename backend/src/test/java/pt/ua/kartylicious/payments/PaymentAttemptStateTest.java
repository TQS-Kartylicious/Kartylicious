package pt.ua.kartylicious.payments;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;

class PaymentAttemptStateTest {

  @Test
  @Requirement({"KARTY-42", "BR12"})
  void compensationIsATerminalStateAndCannotBeFinalized() {
    assertThat(PaymentAttemptState.COMPENSATION_PENDING.canTransitionTo(
            PaymentAttemptState.COMPENSATED))
        .isTrue();
    assertThat(PaymentAttemptState.COMPENSATED.terminal()).isTrue();
    assertThat(PaymentAttemptState.COMPENSATED.canTransitionTo(PaymentAttemptState.FINALIZED))
        .isFalse();
    assertThat(PaymentAttemptState.FINALIZED.terminal()).isTrue();
    assertThat(PaymentAttemptState.DECLINED.terminal()).isTrue();
  }

  @Test
  @Requirement({"KARTY-42", "BR12"})
  void anAmbiguousAuthorizationMustBeReconciledBeforeCompensation() {
    assertThat(
            PaymentAttemptState.RECONCILIATION_REQUIRED.canTransitionTo(
                PaymentAttemptState.COMPENSATION_PENDING))
        .isTrue();
    assertThat(
            PaymentAttemptState.RECONCILIATION_REQUIRED.canTransitionTo(
                PaymentAttemptState.AUTHORIZED))
        .isTrue();
    assertThat(
            PaymentAttemptState.RECONCILIATION_REQUIRED.canTransitionTo(
                PaymentAttemptState.FINALIZED))
        .isFalse();
  }

  @Test
  @Requirement({"KARTY-42", "BR12"})
  void aDeclinedAuthorizationCanNeverBecomeAuthorized() {
    assertThat(PaymentAttemptState.DECLINED.canTransitionTo(PaymentAttemptState.AUTHORIZED))
        .isFalse();
    assertThat(PaymentAttemptState.DECLINED.canTransitionTo(PaymentAttemptState.COMPENSATED))
        .isFalse();
  }
}
