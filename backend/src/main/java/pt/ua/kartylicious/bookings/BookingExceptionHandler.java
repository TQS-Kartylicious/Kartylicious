package pt.ua.kartylicious.bookings;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import jakarta.servlet.http.HttpServletRequest;
import pt.ua.kartylicious.observability.ExpectedBusinessRejection;

@RestControllerAdvice
public class BookingExceptionHandler {
  @ExceptionHandler(BookingValidationException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> validation(BookingValidationException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(KartUnavailableException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> unavailable(
      KartUnavailableException exception, HttpServletRequest request) {
    if (exception.expectedContention()) {
      ExpectedBusinessRejection.mark(request);
    }
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(DepositAuthorizationException.class)
  @ResponseStatus(HttpStatus.PAYMENT_REQUIRED)
  public Map<String, Object> deposit(DepositAuthorizationException exception) {
    var body = new java.util.LinkedHashMap<String, Object>();
    body.put("message", exception.getMessage());
    body.put("requiresAction", exception.requiresCustomerAction());
    body.put("pending", exception.pending());
    if (exception.clientSecret() != null) {
      body.put("clientSecret", exception.clientSecret());
    }
    return body;
  }

  @ExceptionHandler(pt.ua.kartylicious.payments.PaymentAttemptService.IdempotencyConflictException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> idempotencyConflict(RuntimeException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(BookingNotFoundException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  public Map<String, String> notFound(BookingNotFoundException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(BookingAccessDeniedException.class)
  @ResponseStatus(HttpStatus.FORBIDDEN)
  public Map<String, String> accessDenied(BookingAccessDeniedException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(ReservationNotCancellableException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> notCancellable(ReservationNotCancellableException exception) {
    return Map.of("message", exception.getMessage());
  }
}
