package pt.ua.kartylicious.payments;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.kartylicious.bookings.persistence.StripePaymentAdapter;

@RestController
@RequestMapping("/api/stripe")
public class StripeWebhookController {
  private final PaymentWebhookService webhooks;

  public StripeWebhookController(PaymentWebhookService webhooks) {
    this.webhooks = webhooks;
  }

  @PostMapping("/webhook")
  public ResponseEntity<Map<String, String>> webhook(
      @RequestBody String payload,
      @RequestHeader(name = "Stripe-Signature", required = false) String signature) {
    if (signature == null || signature.isBlank()) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST)
          .body(Map.of("message", "Missing Stripe-Signature header."));
    }
    try {
      var event = webhooks.verify(payload, signature);
      if (!webhooks.handle(event)) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(Map.of("message", "Webhook processing will be retried."));
      }
      return ResponseEntity.ok(Map.of("received", "true"));
    } catch (StripePaymentAdapter.InvalidWebhookSignatureException exception) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST)
          .body(Map.of("message", "Invalid webhook signature."));
    }
  }
}
