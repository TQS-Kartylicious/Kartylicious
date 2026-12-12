package pt.ua.kartylicious.municipal.persistence;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import pt.ua.kartylicious.config.MunicipalRulesProperties;
import pt.ua.kartylicious.municipal.MunicipalRulesService;

@Component
public class MunicipalRulesInitializer implements ApplicationRunner {
  private final MunicipalRulesService rules;
  private final MunicipalRulesProperties properties;

  public MunicipalRulesInitializer(
      MunicipalRulesService rules, MunicipalRulesProperties properties) {
    this.rules = rules;
    this.properties = properties;
  }

  @Override
  public void run(ApplicationArguments args) {
    try {
      rules.initializeMaximumReservationDuration(
          properties.getMaximumReservationDurationMinutes());
    } catch (DataIntegrityViolationException concurrentInitialization) {
      // Another instance inserted the initial rule first; the persisted value wins.
    }
  }
}
