package pt.ua.kartylicious.payments;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "payment")
public class PaymentProperties {

  /** Explicit provider selection: {@code stripe} or {@code simulated}. */
  @NotBlank private String provider;

  @NotNull private Duration renewalLead = Duration.ofHours(24);

  @NotBlank private String currency = "eur";

  private boolean stripeWebhookSecretRequired = true;

  private final Stripe stripe = new Stripe();

  public String getProvider() {
    return provider;
  }

  public void setProvider(String provider) {
    this.provider = provider;
  }

  public Duration getRenewalLead() {
    return renewalLead;
  }

  public void setRenewalLead(Duration renewalLead) {
    this.renewalLead = renewalLead;
  }

  public String getCurrency() {
    return currency;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public boolean isStripeWebhookSecretRequired() {
    return stripeWebhookSecretRequired;
  }

  public void setStripeWebhookSecretRequired(boolean stripeWebhookSecretRequired) {
    this.stripeWebhookSecretRequired = stripeWebhookSecretRequired;
  }

  public Stripe getStripe() {
    return stripe;
  }

  public static class Stripe {
    private String secretKey;
    private String publishableKey;
    private String webhookSecret;

    public String getSecretKey() {
      return secretKey;
    }

    public void setSecretKey(String secretKey) {
      this.secretKey = secretKey;
    }

    public String getPublishableKey() {
      return publishableKey;
    }

    public void setPublishableKey(String publishableKey) {
      this.publishableKey = publishableKey;
    }

    public String getWebhookSecret() {
      return webhookSecret;
    }

    public void setWebhookSecret(String webhookSecret) {
      this.webhookSecret = webhookSecret;
    }
  }
}
