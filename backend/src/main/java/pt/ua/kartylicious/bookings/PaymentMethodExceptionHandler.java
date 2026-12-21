package pt.ua.kartylicious.bookings;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class PaymentMethodExceptionHandler {
  @ExceptionHandler(PaymentMethodValidationException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalidCard(PaymentMethodValidationException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(PaymentProviderSetupException.class)
  @ResponseStatus(HttpStatus.BAD_GATEWAY)
  public Map<String, String> providerSetup(PaymentProviderSetupException exception) {
    return Map.of("message", exception.getMessage());
  }
}
