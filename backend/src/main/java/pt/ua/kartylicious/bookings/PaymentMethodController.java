package pt.ua.kartylicious.bookings;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.kartylicious.bookings.port.PaymentMethodSummary;
import pt.ua.kartylicious.bookings.port.PaymentPort;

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

  @PostMapping("/setup-intent")
  public PaymentPort.SetupSession setupIntent(@AuthenticationPrincipal Jwt jwt) {
    return paymentMethodService.createSetupSession(UUID.fromString(jwt.getSubject()));
  }

  @PutMapping
  public ResponseEntity<PaymentMethodSaveResponse> confirm(
      @RequestBody PaymentMethodSetupRequest request, @AuthenticationPrincipal Jwt jwt) {
    if (request == null || request.setupIntentId() == null || request.setupIntentId().isBlank()) {
      throw new PaymentMethodValidationException();
    }
    var summary =
        paymentMethodService.confirmSetup(
            UUID.fromString(jwt.getSubject()), request.setupIntentId());
    return ResponseEntity.status(HttpStatus.OK).body(PaymentMethodSaveResponse.saved(summary));
  }
}
