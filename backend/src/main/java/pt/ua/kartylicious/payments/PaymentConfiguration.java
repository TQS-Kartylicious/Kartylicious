package pt.ua.kartylicious.payments;

import java.util.Locale;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PaymentProperties.class)
public class PaymentConfiguration {

  /**
   * Fails fast when an unknown provider is configured. Both adapters are conditional on the
   * explicit provider value, so a typo must never fall back to the simulator.
   */
  @Bean
  PaymentProviderGuard paymentProviderGuard(PaymentProperties properties) {
    return new PaymentProviderGuard(properties.getProvider());
  }

  static final class PaymentProviderGuard {
    PaymentProviderGuard(String provider) {
      var normalized = provider == null ? "" : provider.toLowerCase(Locale.ROOT).trim();
      if (normalized.isBlank()) {
        throw new IllegalStateException(
            "PAYMENT_PROVIDER is required. Use PAYMENT_PROVIDER=stripe|simulated.");
      }
      if (!normalized.equals("stripe") && !normalized.equals("simulated")) {
        throw new IllegalStateException(
            "Unknown payment provider '" + provider + "'. Use PAYMENT_PROVIDER=stripe|simulated.");
      }
    }
  }
}
