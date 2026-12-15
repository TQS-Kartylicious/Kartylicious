package pt.ua.kartylicious.municipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.faults.MaintenanceTicket;
import pt.ua.kartylicious.faults.port.FaultRepository;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.rides.Ride;
import pt.ua.kartylicious.rides.RideStatus;
import pt.ua.kartylicious.rides.port.RideRepository;

@Service
public class MunicipalBusinessKpiService {
  private static final String CLOSED_TICKET_STATUS = "Closed";

  private final RideRepository rides;
  private final FaultRepository faults;
  private final HubRepository hubs;
  private final MunicipalRulesService rules;
  private final Clock clock;

  public MunicipalBusinessKpiService(
      RideRepository rides,
      FaultRepository faults,
      HubRepository hubs,
      MunicipalRulesService rules,
      Clock clock) {
    this.rides = rides;
    this.faults = faults;
    this.hubs = hubs;
    this.rules = rules;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public BusinessKpis businessKpis(LocalDate startDate, LocalDate endDate) {
    if (startDate == null || endDate == null) {
      throw new MunicipalRulesExceptions.Invalid(MunicipalMessages.DATES_REQUIRED);
    }
    if (endDate.isBefore(startDate)) {
      throw new MunicipalRulesExceptions.Invalid(MunicipalMessages.END_BEFORE_START);
    }

    var fromInclusive = startDate.atStartOfDay(ZoneOffset.UTC).toInstant();
    var toExclusive = endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    var now = clock.instant();
    var overlappingRides = rides.findOverlapping(fromInclusive, toExclusive);
    var periodTickets = faults.findTicketsOpenedOrClosedBetween(fromInclusive, toExclusive);
    var fleet = hubs.findNonRetiredKarts();

    var fleetSize = fleet.size();
    var availableKarts =
        fleet.stream().filter(kart -> kart.status() == KartStatus.AVAILABLE).count();
    var availabilityPercent =
        fleetSize == 0 ? null : percentage(availableKarts, fleetSize);
    var slaTargetPercent = rules.slaAvailabilityTargetPercent();
    var slaMet = fleetSize > 0 && availableKarts * 100 >= slaTargetPercent * fleetSize;
    var hasRideData =
        overlappingRides.stream()
            .anyMatch(ride -> contributesRideData(ride, fromInclusive, toExclusive, now));
    var hasData = hasRideData || !periodTickets.isEmpty();

    return new BusinessKpis(
        startDate,
        endDate,
        hasData,
        hasData ? null : MunicipalMessages.NO_PERIOD_DATA,
        hasRideData && fleetSize > 0
            ? utilizationPercent(
                overlappingRides, fromInclusive, toExclusive, fleetSize, now)
            : null,
        hasRideData
            ? usesPerDay(overlappingRides, startDate, endDate, fromInclusive, toExclusive)
            : null,
        averageRepairTimeHours(periodTickets, fromInclusive, toExclusive),
        availabilityPercent,
        slaTargetPercent,
        slaMet,
        fleetSize,
        availableKarts);
  }

  private boolean contributesRideData(
      Ride ride, Instant fromInclusive, Instant toExclusive, Instant now) {
    if (!ride.startedAt().isBefore(fromInclusive)
        && ride.startedAt().isBefore(toExclusive)) {
      return true;
    }
    if (!ride.startedAt().isBefore(toExclusive)) {
      return false;
    }
    var end = rideEnd(ride, now);
    return end != null && end.isAfter(fromInclusive);
  }

  private Double utilizationPercent(
      List<Ride> ridesInPeriod,
      Instant fromInclusive,
      Instant toExclusive,
      long fleetSize,
      Instant now) {
    var effectiveEnd = now.isBefore(toExclusive) ? now : toExclusive;
    if (!effectiveEnd.isAfter(fromInclusive)) {
      return null;
    }
    var rideSeconds = 0L;
    for (var ride : ridesInPeriod) {
      var overlapEnd = rideEnd(ride, now);
      if (overlapEnd == null) {
        continue;
      }
      var overlapStart =
          ride.startedAt().isBefore(fromInclusive) ? fromInclusive : ride.startedAt();
      var boundedEnd = overlapEnd.isAfter(effectiveEnd) ? effectiveEnd : overlapEnd;
      if (boundedEnd.isAfter(overlapStart)) {
        rideSeconds += Duration.between(overlapStart, boundedEnd).toSeconds();
      }
    }
    var capacitySeconds =
        (double) fleetSize
            * Duration.between(fromInclusive, effectiveEnd).toSeconds();
    return capacitySeconds <= 0 ? null : percentage(rideSeconds, capacitySeconds);
  }

  private Instant rideEnd(Ride ride, Instant now) {
    if (ride.endedAt() != null) {
      return ride.endedAt();
    }
    return ride.status() == RideStatus.ACTIVE ? now : null;
  }

  private Double usesPerDay(
      List<Ride> ridesInPeriod,
      LocalDate startDate,
      LocalDate endDate,
      Instant fromInclusive,
      Instant toExclusive) {
    var startedInPeriod =
        ridesInPeriod.stream()
            .filter(ride -> !ride.startedAt().isBefore(fromInclusive))
            .filter(ride -> ride.startedAt().isBefore(toExclusive))
            .count();
    var inclusiveDays = ChronoUnit.DAYS.between(startDate, endDate) + 1;
    return rounded((double) startedInPeriod / inclusiveDays);
  }

  private Double averageRepairTimeHours(
      List<MaintenanceTicket> periodTickets, Instant fromInclusive, Instant toExclusive) {
    var totalSeconds = 0L;
    var closedTickets = 0;
    for (var ticket : periodTickets) {
      if (!CLOSED_TICKET_STATUS.equalsIgnoreCase(ticket.status())) {
        continue;
      }
      if (ticket.openedAt() == null || ticket.closedAt() == null) {
        continue;
      }
      if (ticket.closedAt().isBefore(fromInclusive)
          || !ticket.closedAt().isBefore(toExclusive)
          || ticket.closedAt().isBefore(ticket.openedAt())) {
        continue;
      }
      totalSeconds += Duration.between(ticket.openedAt(), ticket.closedAt()).toSeconds();
      closedTickets++;
    }
    return closedTickets == 0
        ? null
        : rounded((double) totalSeconds / closedTickets / 3600);
  }

  private static double percentage(double numerator, double denominator) {
    return rounded(numerator / denominator * 100);
  }

  private static double rounded(double value) {
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
  }
}
