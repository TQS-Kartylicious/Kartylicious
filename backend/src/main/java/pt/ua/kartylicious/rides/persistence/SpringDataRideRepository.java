package pt.ua.kartylicious.rides.persistence;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.kartylicious.rides.RideStatus;

interface SpringDataRideRepository extends JpaRepository<JpaRideEntity, UUID> {
  List<JpaRideEntity> findByUserIdAndStatus(UUID userId, RideStatus status);

  Optional<JpaRideEntity> findByIdAndUserIdAndStatus(UUID id, UUID userId, RideStatus status);

  List<JpaRideEntity> findByUserIdAndStatusOrderByEndedAtDescIdAsc(UUID userId, RideStatus status);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from JpaRideEntity r where r.id = :rideId")
  Optional<JpaRideEntity> lockById(UUID rideId);

  @Query(
      "select r from JpaRideEntity r "
          + "where r.status in :statuses "
          + "and r.startedAt < :toExclusive "
          + "and (r.endedAt is null or r.endedAt >= :fromInclusive) "
          + "order by r.startedAt")
  List<JpaRideEntity> findOverlapping(
      @Param("statuses") Collection<RideStatus> statuses,
      @Param("fromInclusive") Instant fromInclusive,
      @Param("toExclusive") Instant toExclusive);
}
