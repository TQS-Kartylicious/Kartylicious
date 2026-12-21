package pt.ua.kartylicious.payments;

import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me/payment-method")
@PreAuthorize("hasRole('END_USER')")
public class PaymentMethodController {
  private final PaymentMethodService paymentMethodService;

  public PaymentMethodController(PaymentMethodService paymentMethodService) {
    this.paymentMethodService = paymentMethodService;
  }

  @GetMapping
  public ResponseEntity<PaymentMethodResponse> get(@AuthenticationPrincipal Jwt jwt) {
    var accountId = UUID.fromString(jwt.getSubject());
    return paymentMethodService
        .find(accountId)
        .map(
            method ->
                ResponseEntity.ok()
                    .eTag(method.etag())
                    .cacheControl(CacheControl.noStore())
                    .body(paymentMethodService.toResponse(method)))
        .orElseGet(
            () -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
  }

  @PostMapping
  public ResponseEntity<PaymentMethodResponse> create(
      @RequestBody PaymentMethodRequest request, @AuthenticationPrincipal Jwt jwt) {
    var saved = paymentMethodService.save(request, UUID.fromString(jwt.getSubject()));
    return ResponseEntity.status(HttpStatus.CREATED)
        .eTag(saved.etag())
        .cacheControl(CacheControl.noStore())
        .body(paymentMethodService.toResponse(saved));
  }

  @PutMapping
  public ResponseEntity<PaymentMethodResponse> replace(
      @RequestBody PaymentMethodRequest request,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @AuthenticationPrincipal Jwt jwt) {
    var updated =
        paymentMethodService.replace(request, UUID.fromString(jwt.getSubject()), ifMatch);
    return ResponseEntity.ok()
        .eTag(updated.etag())
        .cacheControl(CacheControl.noStore())
        .body(paymentMethodService.toResponse(updated));
  }

  @DeleteMapping
  public ResponseEntity<Void> delete(
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @AuthenticationPrincipal Jwt jwt) {
    paymentMethodService.delete(UUID.fromString(jwt.getSubject()), ifMatch);
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }
}
