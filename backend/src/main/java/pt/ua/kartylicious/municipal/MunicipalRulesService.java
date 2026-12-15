package pt.ua.kartylicious.municipal;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.municipal.port.MunicipalRulesRepository;

@Service
public class MunicipalRulesService {
  private final MunicipalRulesRepository rules;

  public MunicipalRulesService(MunicipalRulesRepository rules) {
    this.rules = rules;
  }

  @Transactional(readOnly = true)
  public long maximumReservationDurationMinutes() {
    return rules
        .findMaximumReservationDurationMinutes()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "The maximum reservation duration rule is not initialized."));
  }

  @Transactional
  public RuleUpdate updateMaximumReservationDuration(Long minutes) {
    var positiveMinutes = validPositiveValue(minutes);
    if (rules.lockMaximumReservationDurationMinutes().isEmpty()) {
      rules.insertMaximumReservationDurationMinutes(positiveMinutes);
    } else {
      rules.updateMaximumReservationDurationMinutes(positiveMinutes);
    }
    return new RuleUpdate(positiveMinutes, "Rule updated.");
  }

  @Transactional(readOnly = true)
  public long slaAvailabilityTargetPercent() {
    return rules
        .findSlaAvailabilityTargetPercent()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "The SLA availability target rule is not initialized."));
  }

  @Transactional
  public void initializeMaximumReservationDuration(long defaultMinutes) {
    if (!rules.maximumReservationDurationExists()) {
      rules.insertMaximumReservationDurationMinutes(defaultMinutes);
    }
  }

  @Transactional
  public void initializeSlaAvailabilityTargetPercent(long configuredPercent) {
    var persisted = rules.lockSlaAvailabilityTargetPercent();
    if (persisted.isEmpty()) {
      rules.insertSlaAvailabilityTargetPercent(configuredPercent);
    } else if (persisted.get() != configuredPercent) {
      rules.updateSlaAvailabilityTargetPercent(configuredPercent);
    }
  }

  private long validPositiveValue(Long minutes) {
    if (minutes == null || minutes < 1) {
      throw new MunicipalRulesExceptions.Invalid(MunicipalMessages.POSITIVE_VALUE);
    }
    return minutes;
  }

  public record RuleUpdate(long maximumReservationDurationMinutes, String message) {
  }
}
