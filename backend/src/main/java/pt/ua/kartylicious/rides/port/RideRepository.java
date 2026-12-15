package pt.ua.kartylicious.rides.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.ua.kartylicious.rides.Ride;

public interface RideRepository {
  Ride save(Ride ride);

  List<Ride> findActiveByUser(UUID userId);

  Optional<Ride> findCompletedByIdAndUser(UUID rideId, UUID userId);

  List<Ride> findCompletedByUser(UUID userId);

  Optional<Ride> lockById(UUID rideId);

  /**
   * Returns ACTIVE and COMPLETED rides that started within the half-open period or whose interval
   * extends past its first instant. Zero-length rides that start at the first instant are included.
   */
  List<Ride> findOverlapping(Instant fromInclusive, Instant toExclusive);
}
