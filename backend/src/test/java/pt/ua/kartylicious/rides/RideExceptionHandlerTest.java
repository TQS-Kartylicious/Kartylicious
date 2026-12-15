package pt.ua.kartylicious.rides;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import pt.ua.kartylicious.observability.ExpectedBusinessRejection;

class RideExceptionHandlerTest {
  private final RideExceptionHandler handler = new RideExceptionHandler();

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void marksHubFullAsExpectedWithoutMarkingOtherCompletionConflicts() {
    var fullHubRequest = new MockHttpServletRequest();

    var fullHubResponse = handler.completionConflict(new HubFullException(), fullHubRequest);

    assertThat(fullHubResponse).containsEntry("message", "The hub is full");
    assertThat(ExpectedBusinessRejection.isMarked(fullHubRequest)).isTrue();

    var otherConflictRequest = new MockHttpServletRequest();

    var otherConflictResponse =
        handler.completionConflict(new RideAlreadyCompletedException(), otherConflictRequest);

    assertThat(otherConflictResponse)
        .containsEntry("message", "The ride has already been completed.");
    assertThat(ExpectedBusinessRejection.isMarked(otherConflictRequest)).isFalse();
  }
}
