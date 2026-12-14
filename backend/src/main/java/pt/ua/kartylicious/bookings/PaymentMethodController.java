package pt.ua.kartylicious.bookings;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.kartylicious.bookings.port.PaymentMethodSummary;

@RestController
@RequestMapping("/api/account/payment-method")
@PreAuthorize("hasRole('END_USER')")
public class PaymentMethodController {
  private final PaymentMethodService paymentMethodService;

  public PaymentMethodController(PaymentMethodService paymentMethodService) {
    this.paymentMethodService = paymentMethodService;
  }

  @GetMapping
  public ResponseEntity<PaymentMethodSummary> get(@AuthenticationPrincipal Jwt jwt) {
    return paymentMethodService
        .find(UUID.fromString(jwt.getSubject()))
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  @PutMapping
  public ResponseEntity<PaymentMethodSaveResponse> save(
      @RequestBody PaymentMethodRequest request, @AuthenticationPrincipal Jwt jwt) {
    if (request == null) {
      throw new PaymentMethodValidationException();
    }
    var summary =
        paymentMethodService.save(UUID.fromString(jwt.getSubject()), request.toCardDetails());
    return ResponseEntity.status(HttpStatus.OK).body(PaymentMethodSaveResponse.saved(summary));
  }
}
