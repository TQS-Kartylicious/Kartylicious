package pt.ua.kartylicious.rides.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import pt.ua.kartylicious.rides.Ride;
import pt.ua.kartylicious.rides.RideStatus;
import pt.ua.kartylicious.rides.port.RideRepository;

@Repository
public class JpaRideRepositoryAdapter implements RideRepository {
  private final SpringDataRideRepository repository;

  public JpaRideRepositoryAdapter(SpringDataRideRepository repository) {
    this.repository = repository;
  }

  @Override
  public Ride save(Ride ride) {
    return repository.save(new JpaRideEntity(ride)).toRide();
  }

  @Override
  public List<Ride> findActiveByUser(UUID userId) {
    return repository.findByUserIdAndStatus(userId, RideStatus.ACTIVE).stream()
        .map(JpaRideEntity::toRide)
        .toList();
  }

  @Override
  public Optional<Ride> findCompletedByIdAndUser(UUID rideId, UUID userId) {
    return repository.findByIdAndUserIdAndStatus(rideId, userId, RideStatus.COMPLETED)
        .map(JpaRideEntity::toRide);
  }

  @Override
  public List<Ride> findCompletedByUser(UUID userId) {
    return repository.findByUserIdAndStatusOrderByEndedAtDescIdAsc(userId, RideStatus.COMPLETED)
        .stream()
        .map(JpaRideEntity::toRide)
        .toList();
  }

  @Override
  public Optional<Ride> lockById(UUID rideId) {
    return repository.lockById(rideId).map(JpaRideEntity::toRide);
  }

  @Override
  public List<Ride> findOverlapping(Instant fromInclusive, Instant toExclusive) {
    return repository
        .findOverlapping(
            List.of(RideStatus.ACTIVE, RideStatus.COMPLETED), fromInclusive, toExclusive)
        .stream()
        .map(JpaRideEntity::toRide)
        .toList();
  }
}
