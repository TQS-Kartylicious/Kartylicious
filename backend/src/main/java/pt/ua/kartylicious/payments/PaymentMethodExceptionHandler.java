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

  @ExceptionHandler(PaymentServiceUnavailableException.class)
  @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
  public ResponseEntity<Map<String, String>> unavailable(
      PaymentServiceUnavailableException exception) {
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("message", exception.getMessage()));
  }
}
