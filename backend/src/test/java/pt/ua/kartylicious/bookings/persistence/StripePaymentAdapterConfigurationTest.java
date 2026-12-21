package pt.ua.kartylicious.bookings.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import pt.ua.kartylicious.payments.PaymentProperties;
import pt.ua.kartylicious.payments.persistence.PaymentStore;

class StripePaymentAdapterConfigurationTest {

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void requiresWebhookSecretByDefault() {
    var properties = stripeProperties(true);

    assertThatThrownBy(
            () ->
                new StripePaymentAdapter(
                    mock(PaymentStore.class), properties, Clock.systemUTC()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("STRIPE_WEBHOOK_SECRET is required when PAYMENT_PROVIDER=stripe.");
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void rejectsNonTestModeApiKeysAtStartup() {
    var secretKeyProperties = stripeProperties(false);
    secretKeyProperties.getStripe().setSecretKey("sk_live_not-a-test-key");

    assertThatThrownBy(
            () ->
                new StripePaymentAdapter(
                    mock(PaymentStore.class), secretKeyProperties, Clock.systemUTC()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("must be a Stripe test-mode key");

    var publishableKeyProperties = stripeProperties(false);
    publishableKeyProperties.getStripe().setPublishableKey("pk_live_not-a-test-key");

    assertThatThrownBy(
            () ->
                new StripePaymentAdapter(
                    mock(PaymentStore.class), publishableKeyProperties, Clock.systemUTC()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("must be a Stripe test-mode key");
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void permitsLocalStripeRideTestingWithoutWebhookSecretButRejectsWebhookCalls() {
    var properties = stripeProperties(false);
    var adapter = new StripePaymentAdapter(mock(PaymentStore.class), properties, Clock.systemUTC());

    assertThat(adapter.providerName()).isEqualTo("stripe");
    assertThatThrownBy(() -> adapter.parseWebhook("{}", "invalid"))
        .isInstanceOf(StripePaymentAdapter.InvalidWebhookSignatureException.class);
  }

  private PaymentProperties stripeProperties(boolean requireWebhookSecret) {
    var properties = new PaymentProperties();
    properties.setStripeWebhookSecretRequired(requireWebhookSecret);
    properties.getStripe().setSecretKey("sk_test_for_configuration_test");
    properties.getStripe().setPublishableKey("pk_test_for_configuration_test");
    return properties;
  }
}
