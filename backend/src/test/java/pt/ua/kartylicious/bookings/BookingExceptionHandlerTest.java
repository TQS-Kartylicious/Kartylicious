package pt.ua.kartylicious.bookings;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import pt.ua.kartylicious.observability.ExpectedBusinessRejection;

class BookingExceptionHandlerTest {
  private final BookingExceptionHandler handler = new BookingExceptionHandler();

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void marksOnlyExpectedBookingContentionWithoutChangingTheResponseBody() {
    var expectedRequest = new MockHttpServletRequest();

    var expectedResponse =
        handler.unavailable(new KartUnavailableException(true), expectedRequest);

    assertThat(expectedResponse).containsEntry("message", "The kart is no longer available.");
    assertThat(ExpectedBusinessRejection.isMarked(expectedRequest)).isTrue();

    var ineligibleRequest = new MockHttpServletRequest();

    var ineligibleResponse = handler.unavailable(new KartUnavailableException(), ineligibleRequest);

    assertThat(ineligibleResponse).isEqualTo(expectedResponse);
    assertThat(ExpectedBusinessRejection.isMarked(ineligibleRequest)).isFalse();
  }
}
