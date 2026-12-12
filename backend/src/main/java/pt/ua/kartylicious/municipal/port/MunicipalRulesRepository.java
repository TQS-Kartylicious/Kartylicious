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
}
