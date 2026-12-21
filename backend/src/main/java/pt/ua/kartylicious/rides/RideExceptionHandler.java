package pt.ua.kartylicious.rides;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import jakarta.servlet.http.HttpServletRequest;
import pt.ua.kartylicious.observability.ExpectedBusinessRejection;

@RestControllerAdvice
public class RideExceptionHandler {
  @ExceptionHandler(RideValidationException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> validation(RideValidationException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler({RideKartUnavailableException.class, ActiveRideException.class})
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> conflict(RideException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(LowBatteryException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> lowBattery(LowBatteryException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(RideDepositAuthorizationException.class)
  @ResponseStatus(HttpStatus.PAYMENT_REQUIRED)
  public Map<String, Object> deposit(RideDepositAuthorizationException exception) {
    var body = new java.util.LinkedHashMap<String, Object>();
    body.put("message", exception.getMessage());
    body.put("requiresAction", exception.requiresCustomerAction());
    body.put("pending", exception.pending());
    body.put("retryable", exception.retryable());
    if (exception.clientSecret() != null) {
      body.put("clientSecret", exception.clientSecret());
    }
    return body;
  }

  @ExceptionHandler(RideNotFoundException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  public Map<String, String> notFound(RideNotFoundException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(RideAccessDeniedException.class)
  @ResponseStatus(HttpStatus.FORBIDDEN)
  public Map<String, String> accessDenied(RideAccessDeniedException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler({
    RideAlreadyCompletedException.class,
    UnauthorizedHubException.class,
    HubFullException.class,
    VehicleLockException.class,
    RideCompletionException.class
  })
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> completionConflict(
      RideException exception, HttpServletRequest request) {
    if (exception instanceof HubFullException) {
      ExpectedBusinessRejection.mark(request);
    }
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(FinalPaymentException.class)
  @ResponseStatus(HttpStatus.PAYMENT_REQUIRED)
  public Map<String, String> finalPayment(FinalPaymentException exception) {
    return Map.of("message", exception.getMessage());
  }
}
