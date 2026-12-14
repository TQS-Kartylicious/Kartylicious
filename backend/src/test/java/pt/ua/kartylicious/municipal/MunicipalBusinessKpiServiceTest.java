package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.faults.MaintenanceTicket;
import pt.ua.kartylicious.faults.port.FaultRepository;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.rides.Ride;
import pt.ua.kartylicious.rides.RideStatus;
import pt.ua.kartylicious.rides.port.RideRepository;

@ExtendWith(MockitoExtension.class)
class MunicipalBusinessKpiServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

  @Mock private RideRepository rides;
  @Mock private FaultRepository faults;
  @Mock private HubRepository hubs;
  @Mock private MunicipalRulesService rules;

  private MunicipalBusinessKpiService service;

  @BeforeEach
  void setUp() {
    service =
        new MunicipalBusinessKpiService(
            rides, faults, hubs, rules, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void calculatesUtilizationForTheElapsedPartOfAPeriodThatIncludesNow() {
    var start = LocalDate.parse("2026-12-12");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    var completed =
        ride(
            Instant.parse("2026-12-11T22:00:00Z"),
            Instant.parse("2026-12-12T02:00:00Z"),
            RideStatus.COMPLETED);
    var active = ride(Instant.parse("2026-12-12T06:00:00Z"), null, RideStatus.ACTIVE);
    when(rides.findOverlapping(from, to)).thenReturn(List.of(completed, active));
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.IN_USE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.hasData()).isTrue();
    assertThat(result.message()).isNull();
    assertThat(result.utilizationPercent()).isEqualTo(66.67);
    assertThat(result.usesPerDay()).isEqualTo(1.0);
    assertThat(result.averageRepairTimeHours()).isNull();
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void calculatesUsesPerDayWithInclusiveCalendarDays() {
    var start = LocalDate.parse("2026-12-01");
    var end = LocalDate.parse("2026-12-03");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to))
        .thenReturn(
            List.of(
                ride(Instant.parse("2026-12-01T08:00:00Z"), null, RideStatus.ACTIVE),
                ride(
                    Instant.parse("2026-12-03T23:30:00Z"),
                    Instant.parse("2026-12-04T01:00:00Z"),
                    RideStatus.COMPLETED)));
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.AVAILABLE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, end);

    assertThat(result.usesPerDay()).isEqualTo(0.67);
    assertThat(result.utilizationPercent()).isEqualTo(89.58);
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void averagesOnlyValidClosedTicketsWithinThePeriod() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to)).thenReturn(List.of());
    when(faults.findTicketsOpenedOrClosedBetween(from, to))
        .thenReturn(
            List.of(
                ticket(
                    Instant.parse("2026-12-01T08:00:00Z"),
                    Instant.parse("2026-12-01T10:00:00Z")),
                ticket(
                    Instant.parse("2026-11-30T22:00:00Z"),
                    Instant.parse("2026-12-01T02:00:00Z")),
                ticket(Instant.parse("2026-12-01T09:00:00Z"), null),
                ticket(
                    Instant.parse("2026-12-01T10:00:00Z"),
                    Instant.parse("2026-12-01T12:00:00Z")),
                ticket(
                    Instant.parse("2026-12-01T12:00:00Z"),
                    Instant.parse("2026-12-01T10:00:00Z")),
                ticket(null, Instant.parse("2026-12-01T11:00:00Z"))));
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.AVAILABLE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.averageRepairTimeHours()).isEqualTo(2.67);
    assertThat(result.utilizationPercent()).isNull();
    assertThat(result.usesPerDay()).isNull();
    assertThat(result.hasData()).isTrue();
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void excludesTicketsThatAreNotClosedEvenWhenTheyHaveAClosureTimestamp() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to)).thenReturn(List.of());
    when(faults.findTicketsOpenedOrClosedBetween(from, to))
        .thenReturn(
            List.of(
                ticket(
                    "Open",
                    Instant.parse("2026-12-01T08:00:00Z"),
                    Instant.parse("2026-12-01T10:00:00Z")),
                ticket(
                    "Assigned",
                    Instant.parse("2026-12-01T08:00:00Z"),
                    Instant.parse("2026-12-01T12:00:00Z")),
                ticket(
                    "Closed",
                    Instant.parse("2026-12-01T08:00:00Z"),
                    Instant.parse("2026-12-01T11:00:00Z"))));
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.AVAILABLE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.hasData()).isTrue();
    assertThat(result.averageRepairTimeHours()).isEqualTo(3.0);
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void includesAZeroDurationRideAtTheFirstInstantWithoutCountingARideThatEndsThere() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    var previous = ride(from.minusSeconds(3600), from, RideStatus.COMPLETED);
    var zeroLength = ride(from, from, RideStatus.COMPLETED);
    when(rides.findOverlapping(from, to)).thenReturn(List.of(previous, zeroLength));
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.AVAILABLE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.hasData()).isTrue();
    assertThat(result.utilizationPercent()).isZero();
    assertThat(result.usesPerDay()).isEqualTo(1.0);
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void ignoresARideThatOnlyEndsAtTheFirstInstant() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to))
        .thenReturn(List.of(ride(from.minusSeconds(3600), from, RideStatus.COMPLETED)));
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.AVAILABLE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.hasData()).isFalse();
    assertThat(result.message()).isEqualTo("No data available for this period.");
    assertThat(result.utilizationPercent()).isNull();
    assertThat(result.usesPerDay()).isNull();
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR15"})
  void reportsNoDataOnlyWhenNeitherRidesNorTicketsExist() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to)).thenReturn(List.of());
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.AVAILABLE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.hasData()).isFalse();
    assertThat(result.message()).isEqualTo("No data available for this period.");
    assertThat(result.utilizationPercent()).isNull();
    assertThat(result.usesPerDay()).isNull();
    assertThat(result.averageRepairTimeHours()).isNull();
    assertThat(result.availabilityPercent()).isEqualTo(100.0);
    assertThat(result.slaMet()).isTrue();
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void showsRideMetricsAndAnEmptyRepairMetricWhenOnlyRidesExist() {
    var start = LocalDate.parse("2026-12-12");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to))
        .thenReturn(List.of(ride(Instant.parse("2026-12-12T06:00:00Z"), null, RideStatus.ACTIVE)));
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.IN_USE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.utilizationPercent()).isEqualTo(50.0);
    assertThat(result.usesPerDay()).isEqualTo(1.0);
    assertThat(result.averageRepairTimeHours()).isNull();
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void showsRepairMetricsAndEmptyRideMetricsWhenOnlyTicketsExist() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to)).thenReturn(List.of());
    when(faults.findTicketsOpenedOrClosedBetween(from, to))
        .thenReturn(
            List.of(
                ticket(
                    Instant.parse("2026-12-01T08:00:00Z"),
                    Instant.parse("2026-12-01T12:00:00Z"))));
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.AVAILABLE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.averageRepairTimeHours()).isEqualTo(4.0);
    assertThat(result.utilizationPercent()).isNull();
    assertThat(result.usesPerDay()).isNull();
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR15"})
  void countsOnlyAvailableKartsAndComparesTheUnroundedRatioWithTheTarget() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to)).thenReturn(List.of());
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts())
        .thenReturn(
            List.of(
                kart("K-1", KartStatus.AVAILABLE, 80),
                kart("K-2", KartStatus.RESERVED, 70),
                kart("K-3", KartStatus.LOW_BATTERY, 19),
                kart("K-4", KartStatus.INACTIVE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(25L, 26L);

    var met = service.businessKpis(start, start);
    var breached = service.businessKpis(start, start);

    assertThat(met.availableKarts()).isEqualTo(1);
    assertThat(met.availabilityPercent()).isEqualTo(25.0);
    assertThat(met.slaTargetPercent()).isEqualTo(25);
    assertThat(met.slaMet()).isTrue();
    assertThat(breached.availableKarts()).isEqualTo(1);
    assertThat(breached.availabilityPercent()).isEqualTo(25.0);
    assertThat(breached.slaTargetPercent()).isEqualTo(26);
    assertThat(breached.slaMet()).isFalse();
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR15"})
  void doesNotLetAnAvailabilityBelowTheTargetRoundUpToMeetTheSla() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to)).thenReturn(List.of());
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts())
        .thenReturn(
            IntStream.range(0, 1019)
                .mapToObj(
                    index ->
                        index < 968
                            ? kart("A-" + index, KartStatus.AVAILABLE, 80)
                            : kart("R-" + index, KartStatus.RESERVED, 80))
                .toList());
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.availableKarts()).isEqualTo(968);
    assertThat(result.fleetSize()).isEqualTo(1019);
    assertThat(result.availabilityPercent()).isEqualTo(95.0);
    assertThat(result.slaMet()).isFalse();
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR15"})
  void reportsAnUnknownAvailabilityWhenTheFleetIsEmpty() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to))
        .thenReturn(List.of(ride(Instant.parse("2026-12-01T06:00:00Z"), null, RideStatus.ACTIVE)));
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts()).thenReturn(List.of());
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.fleetSize()).isZero();
    assertThat(result.availableKarts()).isZero();
    assertThat(result.availabilityPercent()).isNull();
    assertThat(result.slaMet()).isFalse();
    assertThat(result.utilizationPercent()).isNull();
    assertThat(result.usesPerDay()).isEqualTo(1.0);
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void ignoresCompletedRidesWithMissingOrInvalidEndTimestamps() {
    var start = LocalDate.parse("2026-12-01");
    var from = start.atStartOfDay(ZoneOffset.UTC).toInstant();
    var to = start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    when(rides.findOverlapping(from, to))
        .thenReturn(
            List.of(
                ride(Instant.parse("2026-12-01T06:00:00Z"), null, RideStatus.COMPLETED),
                ride(
                    Instant.parse("2026-12-01T08:00:00Z"),
                    Instant.parse("2026-12-01T07:00:00Z"),
                    RideStatus.COMPLETED)));
    when(faults.findTicketsOpenedOrClosedBetween(from, to)).thenReturn(List.of());
    when(hubs.findNonRetiredKarts()).thenReturn(List.of(kart("K-1", KartStatus.AVAILABLE, 80)));
    when(rules.slaAvailabilityTargetPercent()).thenReturn(95L);

    var result = service.businessKpis(start, start);

    assertThat(result.utilizationPercent()).isZero();
    assertThat(result.usesPerDay()).isEqualTo(2.0);
  }

  @Test
  @Requirement({"KARTY-45", "BR12"})
  void rejectsAnEndDateBeforeTheStartDateWithTheRequiredMessage() {
    assertThatThrownBy(
            () ->
                service.businessKpis(
                    LocalDate.parse("2026-12-03"), LocalDate.parse("2026-12-01")))
        .isInstanceOf(MunicipalRulesExceptions.Invalid.class)
        .hasMessage("The end date must be after the start date.");

    verifyNoInteractions(rides, faults, hubs, rules);
  }

  private Ride ride(Instant startedAt, Instant endedAt, RideStatus status) {
    var id = UUID.randomUUID();
    return new Ride(
        id,
        UUID.randomUUID(),
        "central-square",
        "K-1",
        startedAt,
        endedAt,
        endedAt == null ? null : "riverside-park",
        endedAt == null ? null : new BigDecimal("2.00"),
        id,
        status);
  }

  private MaintenanceTicket ticket(Instant openedAt, Instant closedAt) {
    return ticket(closedAt == null ? "Open" : "Closed", openedAt, closedAt);
  }

  private MaintenanceTicket ticket(String status, Instant openedAt, Instant closedAt) {
    return new MaintenanceTicket(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "K-1",
        "NORMAL",
        status,
        openedAt,
        "Synthetic fault",
        openedAt == null ? null : openedAt.plusSeconds(86_400),
        null,
        closedAt,
        closedAt == null ? null : "Synthetic repair");
  }

  private Kart kart(String id, KartStatus status, int batteryLevel) {
    return new Kart(id, id, batteryLevel, status, true, false);
  }
}
