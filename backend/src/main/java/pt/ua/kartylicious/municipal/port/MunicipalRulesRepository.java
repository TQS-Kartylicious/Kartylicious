package pt.ua.kartylicious.municipal.port;

import java.util.Optional;

public interface MunicipalRulesRepository {
  Optional<Long> findMaximumReservationDurationMinutes();

  boolean maximumReservationDurationExists();

  void insertMaximumReservationDurationMinutes(long minutes);

  /** The caller holds the rule lock. */
  Optional<Long> lockMaximumReservationDurationMinutes();

  /** The caller holds the rule lock. */
  void updateMaximumReservationDurationMinutes(long minutes);

  Optional<Long> findSlaAvailabilityTargetPercent();

  void insertSlaAvailabilityTargetPercent(long percent);

  /** The caller holds the rule lock. */
  Optional<Long> lockSlaAvailabilityTargetPercent();

  /** The caller holds the rule lock. */
  void updateSlaAvailabilityTargetPercent(long percent);
}
