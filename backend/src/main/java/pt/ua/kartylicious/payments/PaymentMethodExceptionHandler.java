package pt.ua.kartylicious.payments;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class PaymentMethodExceptionHandler {

  @ExceptionHandler(InvalidCardDetailsException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalid(InvalidCardDetailsException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(PaymentMethodAlreadyExistsException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> duplicate(PaymentMethodAlreadyExistsException exception) {
    return Map.of("message", exception.getMessage());
  }
}
