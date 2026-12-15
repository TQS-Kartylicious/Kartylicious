package pt.ua.kartylicious.hubs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.bookings.port.BookingRepository;
import pt.ua.kartylicious.faults.FaultService;
import pt.ua.kartylicious.hubs.port.HubRepository;

@ExtendWith(MockitoExtension.class)
@Tag("BR14")
class FleetTelemetryServiceTest {
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");

  @Mock private HubRepository hubs;
  @Mock private BookingRepository bookings;
  @Mock private FaultService faults;
  @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  @InjectMocks private FleetTelemetryService service;

  @Test
  void admitsAThresholdReadingAtDatabasePrecisionWithoutOpeningATicket() {
    when(hubs.lockKartById("K-101")).thenReturn(Optional.of(
        new Kart("K-101", "Kart", 19, KartStatus.LOW_BATTERY, true, false)));
    when(bookings.hasUnexpiredReservation("K-101", NOW)).thenReturn(true);
    var time = NOW.minusSeconds(1);
    when(hubs.recordTelemetry(any(TelemetryObservation.class), eq(true)))
        .thenReturn(new TelemetryRecordResult(true, false));

    var result =
        service.ingest(
            new TelemetryObservation("K-101", null, 20, true, false, time.plusNanos(999)));

    verify(hubs).recordTelemetry(new TelemetryObservation("K-101", null, 20, true, false, time), true);
    assertThat(result).isEqualTo(new TelemetryRecordResult(true, false));
    verifyNoInteractions(faults);
  }

  @Test
  void rejectsFutureDatedReadingsBeforeTouchingTheFleet() {
    assertThatThrownBy(
            () -> service.ingest(new TelemetryObservation("K-101", null, 20, true, false,
                NOW.plusNanos(1))))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(hubs, bookings, faults);
  }

  @Test
  @Requirement("KARTY-53")
  void appliesAValidObservationAndOpensCriticalWorkForANewFault() {
    var observedAt = NOW.minusSeconds(2);
    var observation =
        new TelemetryObservation("K-53", "riverside-park", 55, false, true, observedAt);
    when(hubs.hubExists("riverside-park")).thenReturn(true);
    when(hubs.lockKartById("K-53")).thenReturn(Optional.of(
        new Kart("K-53", "Kart", 84, KartStatus.AVAILABLE, true, false)));
    when(hubs.recordTelemetry(observation, false))
        .thenReturn(new TelemetryRecordResult(true, true));

    service.ingest(observation);

    verify(hubs).recordTelemetry(observation, false);
    verify(faults).reportCriticalTelemetry("K-53", observedAt);
  }

  @Test
  @Requirement("KARTY-53")
  void doesNotOpenCriticalWorkWhenTheObservationDoesNotCreateANewFault() {
    when(hubs.lockKartById("K-53")).thenReturn(Optional.of(
        new Kart("K-53", "Kart", 55, KartStatus.AVAILABLE, true, false)));
    when(hubs.recordTelemetry(any(TelemetryObservation.class), eq(false)))
        .thenReturn(new TelemetryRecordResult(true, false));

    service.ingest(
        new TelemetryObservation("K-53", null, 56, true, true, NOW.minusSeconds(1)));

    verify(hubs).recordTelemetry(any(TelemetryObservation.class), eq(false));
    verifyNoInteractions(faults);
  }

  @Test
  @Requirement({"KARTY-47", "BR14"})
  void reportsAHandledStaleObservationAsNotAppliedWithoutOpeningFaultWork() {
    var stale =
        new TelemetryObservation("K-53", null, 56, true, true, NOW.minusSeconds(1));
    when(hubs.lockKartById("K-53"))
        .thenReturn(Optional.of(new Kart("K-53", "Kart", 55, KartStatus.AVAILABLE, true, false)));
    when(hubs.recordTelemetry(stale, false))
        .thenReturn(TelemetryRecordResult.notApplied());

    var result = service.ingest(stale);

    assertThat(result).isEqualTo(TelemetryRecordResult.notApplied());
    verifyNoInteractions(faults);
  }

  @Test
  @Requirement("KARTY-53")
  void rejectsMissingFutureAndOutOfRangeObservationsBeforeTouchingTheFleet() {
    assertThatThrownBy(() -> service.ingest(
        new TelemetryObservation("K-53", null, 21, true, false, null)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid telemetry");
    assertThatThrownBy(() -> service.ingest(
        new TelemetryObservation("K-53", null, 21, true, false, NOW.plusNanos(1))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid telemetry");
    assertThatThrownBy(() -> service.ingest(
        new TelemetryObservation("K-53", null, -1, true, false, NOW.minusSeconds(1))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid telemetry");
    assertThatThrownBy(() -> service.ingest(
        new TelemetryObservation("K-53", null, 101, true, false, NOW.minusSeconds(1))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid telemetry");

    verifyNoInteractions(hubs, bookings, faults);
  }

  @Test
  @Requirement("KARTY-53")
  void rejectsAnUnknownReportedHubWithoutChangingFleetState() {
    when(hubs.hubExists("unknown-hub")).thenReturn(false);

    assertThatThrownBy(() -> service.ingest(
        new TelemetryObservation("K-53", "unknown-hub", 80, true, false, NOW.minusSeconds(1))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Unknown observed hub");

    verify(hubs).hubExists("unknown-hub");
    verify(hubs, never()).lockKartById(anyString());
    verify(hubs, never()).recordTelemetry(any(), anyBoolean());
    verifyNoInteractions(bookings, faults);
  }

  @Test
  @Requirement("KARTY-53")
  void rejectsUnknownKartsWithoutRecordingTelemetryOrOpeningFaultWork() {
    when(hubs.lockKartById("unknown-kart")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.ingest(
        new TelemetryObservation("unknown-kart", null, 80, true, false, NOW.minusSeconds(1))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Unknown observed kart");

    verify(hubs).lockKartById("unknown-kart");
    verify(hubs, never()).recordTelemetry(any(), anyBoolean());
    verifyNoInteractions(bookings, faults);
  }
}
