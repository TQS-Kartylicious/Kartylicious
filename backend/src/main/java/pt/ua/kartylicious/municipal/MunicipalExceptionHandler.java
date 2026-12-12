package pt.ua.kartylicious.municipal;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class MunicipalExceptionHandler {
  @ExceptionHandler(MunicipalRulesExceptions.Invalid.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalid(MunicipalRulesExceptions.Invalid error) {
    return Map.of("message", error.getMessage());
  }

  @ExceptionHandler(MunicipalRulesExceptions.Missing.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  public Map<String, String> missing(MunicipalRulesExceptions.Missing error) {
    return Map.of("message", error.getMessage());
  }

  @ExceptionHandler(MunicipalRulesExceptions.Conflict.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> conflict(MunicipalRulesExceptions.Conflict error) {
    return Map.of("message", error.getMessage());
  }
}
