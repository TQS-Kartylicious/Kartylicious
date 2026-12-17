package pt.ua.kartylicious.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({
  MunicipalRulesProperties.class,
  TechnicalMetricsProperties.class
})
public class DomainConfiguration {

  @Bean
  Clock systemClock() {
    return Clock.systemUTC();
  }
}
