package pt.ua.kartylicious.hubs.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.TelemetryObservation;
import pt.ua.kartylicious.hubs.TelemetryRecordResult;

class JpaKartEntityTest {
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");

  @Test
  @Requirement("KARTY-50")
  void mapsKartFieldsAndMarksCriticalAvailableKartForMaintenance() {
    var hub = new JpaHubEntity(new Hub("hub-1", "Hub", "Address", 2, List.of()));
    var entity = new JpaKartEntity(
        new Kart("kart-1", "Blue kart", 80, KartStatus.AVAILABLE, true, false), hub);

    assertThat(entity.getId()).isEqualTo("kart-1");
    assertThat(entity.getName()).isEqualTo("Blue kart");
    assertThat(entity.getBatteryLevel()).isEqualTo(80);
    assertThat(entity.isActive()).isTrue();
    assertThat(entity.hasCriticalFault()).isFalse();
    assertThat(entity.toKart())
        .isEqualTo(new Kart("kart-1", "Blue kart", 80, KartStatus.AVAILABLE, true, false));

    entity.flagCriticalFault();

    assertThat(entity.hasCriticalFault()).isTrue();
    assertThat(entity.getStatus()).isEqualTo(KartStatus.IN_MAINTENANCE);
  }

  @Test
  @Requirement("KARTY-50")
  void criticalFaultDoesNotChangeInUseOrInactiveKartStatus() {
    var inUse = kart(KartStatus.IN_USE, true, 80);
    var inactive = kart(KartStatus.INACTIVE, false, 80);

    inUse.flagCriticalFault();
    inactive.flagCriticalFault();

    assertThat(inUse.getStatus()).isEqualTo(KartStatus.IN_USE);
    assertThat(inactive.getStatus()).isEqualTo(KartStatus.INACTIVE);
    assertThat(inUse.hasCriticalFault()).isTrue();
    assertThat(inactive.hasCriticalFault()).isTrue();
  }

  @Test
  @Requirement("KARTY-52")
  void finalMaintenanceReconciliationPreservesLowBatteryAndInactiveStates() {
    var lowBattery = kart(KartStatus.IN_MAINTENANCE, true, 19);
    var inactive = kart(KartStatus.IN_MAINTENANCE, false, 80);
    var ready = kart(KartStatus.IN_MAINTENANCE, true, 20);
    lowBattery.flagCriticalFault();
    inactive.flagCriticalFault();
    ready.flagCriticalFault();

    lowBattery.completeMaintenance();
    inactive.completeMaintenance();
    ready.completeMaintenance();

    assertThat(lowBattery.getStatus()).isEqualTo(KartStatus.LOW_BATTERY);
    assertThat(lowBattery.hasCriticalFault()).isFalse();
    assertThat(inactive.getStatus()).isEqualTo(KartStatus.INACTIVE);
    assertThat(inactive.hasCriticalFault()).isFalse();
    assertThat(ready.getStatus()).isEqualTo(KartStatus.AVAILABLE);
    assertThat(ready.hasCriticalFault()).isFalse();
  }

  @Test
  @Requirement("KARTY-55")
  void retiredKartRemainsTerminalAcrossMaintenanceTelemetryReservationsAndAvailabilityUpdates() {
    var retired = kart(KartStatus.IN_MAINTENANCE, false, 80);
    retired.retire("end of life");

    assertThat(retired.completeMaintenance()).isFalse();
    assertThat(retired.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-2", 19, false, true, NOW), false))
        .isEqualTo(new TelemetryRecordResult(true, true));
    retired.reconcileReservation(true);
    retired.setStatus(KartStatus.AVAILABLE);
    retired.updateAvailability(true, KartStatus.AVAILABLE);

    assertThat(retired.getStatus()).isEqualTo(KartStatus.RETIRED);
    assertThat(retired.isActive()).isFalse();
    assertThat(read(retired, "retirementReason")).isEqualTo("end of life");
    assertThat(read(retired, "hub")).isNull();
  }

  @Test
  @Requirement("KARTY-50")
  void telemetryIgnoresOldReadingsAndTransitionsLowBatteryAndCriticalFaults() {
    var entity = kart(KartStatus.AVAILABLE, true, 40);
    var current = new TelemetryObservation("kart-1", "hub-1", 19, false, false, NOW);
    assertThat(entity.applyTelemetry(current, false))
        .isEqualTo(new TelemetryRecordResult(true, false));
    assertThat(entity.getStatus()).isEqualTo(KartStatus.LOW_BATTERY);
    assertThat(entity.getTelemetryHubId()).isEqualTo("hub-1");
    assertThat(entity.getTelemetryRecordedAt()).isEqualTo(NOW);

    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-2", 100, false, false, NOW), true))
        .isEqualTo(TelemetryRecordResult.notApplied());
    assertThat(entity.getBatteryLevel()).isEqualTo(19);

    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-1", 20, false, false, NOW.plusSeconds(1)), true))
        .isEqualTo(new TelemetryRecordResult(true, false));
    assertThat(entity.getStatus()).isEqualTo(KartStatus.RESERVED);

    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-1", 80, false, true, NOW.plusSeconds(2)), false))
        .isEqualTo(new TelemetryRecordResult(true, true));
    assertThat(entity.getStatus()).isEqualTo(KartStatus.IN_MAINTENANCE);
    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-1", 80, false, true, NOW.plusSeconds(3)), false))
        .isEqualTo(new TelemetryRecordResult(true, false));
  }

  @Test
  @Requirement("KARTY-50")
  void telemetryRestoresAvailableStateAndReservationReconciliationUsesKartEligibility() {
    var lowBattery = kart(KartStatus.LOW_BATTERY, true, 19);
    assertThat(lowBattery.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-1", 20, false, false, NOW), false))
        .isEqualTo(new TelemetryRecordResult(true, false));
    assertThat(lowBattery.getStatus()).isEqualTo(KartStatus.AVAILABLE);

    var reserved = kart(KartStatus.RESERVED, true, 80);
    reserved.reconcileReservation(true);
    assertThat(reserved.getStatus()).isEqualTo(KartStatus.RESERVED);
    reserved.reconcileReservation(false);
    assertThat(reserved.getStatus()).isEqualTo(KartStatus.AVAILABLE);

    var low = kart(KartStatus.RESERVED, true, 19);
    low.reconcileReservation(true);
    assertThat(low.getStatus()).isEqualTo(KartStatus.LOW_BATTERY);

    var faulted = kart(KartStatus.RESERVED, true, 80);
    faulted.flagCriticalFault();
    faulted.reconcileReservation(false);
    assertThat(faulted.getStatus()).isEqualTo(KartStatus.IN_MAINTENANCE);

    var inactive = kart(KartStatus.RESERVED, false, 80);
    inactive.reconcileReservation(true);
    assertThat(inactive.getStatus()).isEqualTo(KartStatus.INACTIVE);
  }

  @Test
  @Requirement("KARTY-53")
  void appliesBatteryLockAndReportedLocationWithoutMovingTheParkedHub() {
    var entity = kart(KartStatus.AVAILABLE, true, 80);

    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-2", 55, false, false, NOW), false))
        .isEqualTo(new TelemetryRecordResult(true, false));

    assertThat(entity.getBatteryLevel()).isEqualTo(55);
    assertThat(entity.getTelemetryHubId()).isEqualTo("hub-2");
    assertThat(entity.getTelemetryRecordedAt()).isEqualTo(NOW);
    assertThat((Boolean) read(entity, "locked")).isFalse();
    assertThat(((JpaHubEntity) read(entity, "hub")).getId()).isEqualTo("hub-1");
    assertThat(entity.getStatus()).isEqualTo(KartStatus.AVAILABLE);

    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-3", 56, true, false, NOW.plusSeconds(1)), false))
        .isEqualTo(new TelemetryRecordResult(true, false));
    assertThat((Boolean) read(entity, "locked")).isTrue();
    assertThat(entity.getTelemetryHubId()).isEqualTo("hub-3");
    assertThat(((JpaHubEntity) read(entity, "hub")).getId()).isEqualTo("hub-1");
  }

  @Test
  @Requirement("KARTY-53")
  void appliesTheBr1BatteryBoundaryThroughTelemetryTransitions() {
    var boundary = kart(KartStatus.LOW_BATTERY, true, 19);
    assertThat(boundary.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-1", 19, true, false, NOW), false))
        .isEqualTo(new TelemetryRecordResult(true, false));
    assertThat(boundary.getStatus()).isEqualTo(KartStatus.LOW_BATTERY);

    assertThat(boundary.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-1", 20, true, false, NOW.plusSeconds(1)), false))
        .isEqualTo(new TelemetryRecordResult(true, false));
    assertThat(boundary.getStatus()).isEqualTo(KartStatus.AVAILABLE);

    var belowBoundary = kart(KartStatus.AVAILABLE, true, 20);
    assertThat(belowBoundary.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-1", 19, true, false, NOW), false))
        .isEqualTo(new TelemetryRecordResult(true, false));
    assertThat(belowBoundary.getStatus()).isEqualTo(KartStatus.LOW_BATTERY);
  }

  @Test
  @Requirement("KARTY-53")
  void latchesCriticalFaultsAfterLaterHealthyTelemetry() {
    var entity = kart(KartStatus.AVAILABLE, true, 80);

    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-2", 79, false, true, NOW), false))
        .isEqualTo(new TelemetryRecordResult(true, true));
    assertThat(entity.hasCriticalFault()).isTrue();
    assertThat(entity.getStatus()).isEqualTo(KartStatus.IN_MAINTENANCE);

    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-3", 95, true, false, NOW.plusSeconds(1)), false))
        .isEqualTo(new TelemetryRecordResult(true, false));
    assertThat(entity.hasCriticalFault()).isTrue();
    assertThat(entity.getStatus()).isEqualTo(KartStatus.IN_MAINTENANCE);
    assertThat(entity.getBatteryLevel()).isEqualTo(95);
    assertThat(entity.getTelemetryHubId()).isEqualTo("hub-3");
  }

  @Test
  @Requirement({"KARTY-47", "KARTY-53", "BR14"})
  void staleTelemetryLeavesTheNewerSnapshotAndFaultStateUntouched() {
    var entity = kart(KartStatus.AVAILABLE, true, 80);
    var newerAt = NOW.plusSeconds(10);
    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-2", 70, false, false, newerAt), false))
        .isEqualTo(new TelemetryRecordResult(true, false));

    assertThat(entity.applyTelemetry(
        new TelemetryObservation("kart-1", "hub-1", 10, true, true, NOW), false))
        .isEqualTo(TelemetryRecordResult.notApplied());

    assertThat(entity.getBatteryLevel()).isEqualTo(70);
    assertThat((Boolean) read(entity, "locked")).isFalse();
    assertThat(entity.getTelemetryHubId()).isEqualTo("hub-2");
    assertThat(entity.getTelemetryRecordedAt()).isEqualTo(newerAt);
    assertThat(entity.hasCriticalFault()).isFalse();
    assertThat(entity.getStatus()).isEqualTo(KartStatus.AVAILABLE);
  }

  private static Object read(Object target, String fieldName) {
    try {
      Field field = target.getClass().getDeclaredField(fieldName);
      field.setAccessible(true);
      return field.get(target);
    } catch (ReflectiveOperationException exception) {
      throw new AssertionError("Cannot read " + fieldName, exception);
    }
  }

  private JpaKartEntity kart(KartStatus status, boolean active, int batteryLevel) {
    var hub = new JpaHubEntity(new Hub("hub-1", "Hub", "Address", 2, List.of()));
    return new JpaKartEntity(
        new Kart("kart-1", "Blue kart", batteryLevel, status, active, false), hub);
  }
}
