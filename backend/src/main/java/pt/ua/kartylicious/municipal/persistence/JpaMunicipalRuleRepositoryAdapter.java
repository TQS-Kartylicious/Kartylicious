package pt.ua.kartylicious.municipal.persistence;

import java.util.Optional;
import org.springframework.stereotype.Repository;
import pt.ua.kartylicious.municipal.port.MunicipalRulesRepository;

@Repository
public class JpaMunicipalRuleRepositoryAdapter implements MunicipalRulesRepository {
  static final String MAXIMUM_RESERVATION_DURATION_KEY = "maximum-reservation-duration-minutes";

  private final SpringDataMunicipalRuleRepository repository;

  public JpaMunicipalRuleRepositoryAdapter(SpringDataMunicipalRuleRepository repository) {
    this.repository = repository;
  }

  @Override
  public Optional<Long> findMaximumReservationDurationMinutes() {
    return repository.findValueByKey(MAXIMUM_RESERVATION_DURATION_KEY);
  }

  @Override
  public boolean maximumReservationDurationExists() {
    return repository.existsById(MAXIMUM_RESERVATION_DURATION_KEY);
  }

  @Override
  public void insertMaximumReservationDurationMinutes(long minutes) {
    repository.saveAndFlush(
        new JpaMunicipalRuleEntity(MAXIMUM_RESERVATION_DURATION_KEY, minutes));
  }

  @Override
  public Optional<Long> lockMaximumReservationDurationMinutes() {
    return repository.lockByKey(MAXIMUM_RESERVATION_DURATION_KEY).map(JpaMunicipalRuleEntity::getValue);
  }

  @Override
  public void updateMaximumReservationDurationMinutes(long minutes) {
    repository
        .lockByKey(MAXIMUM_RESERVATION_DURATION_KEY)
        .ifPresent(rule -> rule.setValue(minutes));
  }
}
