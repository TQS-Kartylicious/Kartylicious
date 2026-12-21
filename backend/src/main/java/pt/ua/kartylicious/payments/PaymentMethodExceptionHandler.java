package pt.ua.kartylicious.payments;

import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pt.ua.kartylicious.bookings.port.PaymentServiceUnavailableException;

@RestControllerAdvice
public class PaymentMethodExceptionHandler {

  @ExceptionHandler(InvalidCardDetailsException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public ResponseEntity<Map<String, String>> invalid(InvalidCardDetailsException exception) {
    return ResponseEntity.badRequest()
        .cacheControl(CacheControl.noStore())
        .body(Map.of("message", exception.getMessage()));
  }

  @ExceptionHandler(PaymentMethodAlreadyExistsException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public ResponseEntity<Map<String, String>> duplicate(
      PaymentMethodAlreadyExistsException exception) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("message", exception.getMessage()));
  }

  @ExceptionHandler(PaymentMethodPreconditionRequiredException.class)
  @ResponseStatus(HttpStatus.PRECONDITION_REQUIRED)
  public ResponseEntity<Map<String, String>> preconditionRequired(
      PaymentMethodPreconditionRequiredException exception) {
    return ResponseEntity.status(HttpStatus.PRECONDITION_REQUIRED)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("message", exception.getMessage()));
  }

  @ExceptionHandler(PaymentMethodPreconditionFailedException.class)
  @ResponseStatus(HttpStatus.PRECONDITION_FAILED)
  public ResponseEntity<Map<String, String>> preconditionFailed(
      PaymentMethodPreconditionFailedException exception) {
    return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("message", exception.getMessage()));
  }

  @ExceptionHandler(MissingPaymentMethodException.class)
  @ResponseStatus(HttpStatus.PAYMENT_REQUIRED)
  public ResponseEntity<Map<String, String>> missing(MissingPaymentMethodException exception) {
    return paymentRequired("PAYMENT_METHOD_MISSING", exception.getMessage());
  }

  @ExceptionHandler(ExpiredPaymentMethodException.class)
  @ResponseStatus(HttpStatus.PAYMENT_REQUIRED)
  public ResponseEntity<Map<String, String>> expired(ExpiredPaymentMethodException exception) {
    return paymentRequired("PAYMENT_METHOD_EXPIRED", exception.getMessage());
  }

  @ExceptionHandler(PaymentDeclinedException.class)
  @ResponseStatus(HttpStatus.PAYMENT_REQUIRED)
  public ResponseEntity<Map<String, String>> declined(PaymentDeclinedException exception) {
    return paymentRequired("PAYMENT_DECLINED", exception.getMessage());
  }

  @ExceptionHandler(PaymentServiceUnavailableException.class)
  @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
  public ResponseEntity<Map<String, String>> unavailable(
      PaymentServiceUnavailableException exception) {
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("message", exception.getMessage()));
  }

  private ResponseEntity<Map<String, String>> paymentRequired(String code, String message) {
    return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("code", code, "message", message));
  }
}
