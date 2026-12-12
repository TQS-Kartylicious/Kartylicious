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
    initialize(
        () ->
            rules.initializeMaximumReservationDuration(
                properties.getMaximumReservationDurationMinutes()));
    initialize(
        () ->
            rules.initializeSlaAvailabilityTargetPercent(
                properties.getSlaAvailabilityTargetPercent()));
  }

  private void initialize(Runnable rule) {
    try {
      rule.run();
    } catch (DataIntegrityViolationException concurrentInitialization) {
      // Another instance inserted the initial rule first; the persisted value wins.
    }
  }
}
