package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.municipal.port.MunicipalRulesRepository;

@ExtendWith(MockitoExtension.class)
class MunicipalRulesServiceTest {

  @Mock private MunicipalRulesRepository repository;

  private MunicipalRulesService service;

  @BeforeEach
  void setUp() {
    service = new MunicipalRulesService(repository);
  }

  @Test
  @Requirement({"KARTY-44", "BR3"})
  void readsThePersistedMaximumReservationDuration() {
    when(repository.findMaximumReservationDurationMinutes()).thenReturn(Optional.of(45L));

    assertThat(service.maximumReservationDurationMinutes()).isEqualTo(45);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(longs = {-1, 0})
  @Requirement({"KARTY-44", "BR3"})
  void rejectsNonPositiveMaximumReservationDurations(Long minutes) {
    assertThatThrownBy(() -> service.updateMaximumReservationDuration(minutes))
        .isInstanceOf(MunicipalRulesExceptions.Invalid.class)
        .hasMessage("The value must be a positive number.");

    verify(repository, never()).lockMaximumReservationDurationMinutes();
    verify(repository, never()).updateMaximumReservationDurationMinutes(minutes == null ? 0 : minutes);
  }

  @Test
  @Requirement({"KARTY-44", "BR3"})
  void updatesTheLockedRuleAndReturnsTheRequiredMessage() {
    when(repository.lockMaximumReservationDurationMinutes()).thenReturn(Optional.of(60L));

    var result = service.updateMaximumReservationDuration(30L);

    assertThat(result.maximumReservationDurationMinutes()).isEqualTo(30);
    assertThat(result.message()).isEqualTo("Rule updated.");
    verify(repository).updateMaximumReservationDurationMinutes(30L);
  }

  @Test
  @Requirement("KARTY-44")
  void createsTheRuleWhenItIsMissingDuringAnUpdate() {
    when(repository.lockMaximumReservationDurationMinutes()).thenReturn(Optional.empty());

    service.updateMaximumReservationDuration(25L);

    verify(repository).insertMaximumReservationDurationMinutes(25L);
    verify(repository, never()).updateMaximumReservationDurationMinutes(25L);
  }

  @Test
  @Requirement("KARTY-44")
  void initializesTheRuleOnlyWhenItDoesNotExist() {
    when(repository.maximumReservationDurationExists()).thenReturn(false, true);

    service.initializeMaximumReservationDuration(60L);
    service.initializeMaximumReservationDuration(90L);

    verify(repository).insertMaximumReservationDurationMinutes(60L);
    verify(repository, never()).insertMaximumReservationDurationMinutes(90L);
  }

  @Test
  @Requirement("KARTY-44")
  void failsClearlyWhenTheRuleHasNotBeenInitialized() {
    when(repository.findMaximumReservationDurationMinutes()).thenReturn(Optional.empty());

    assertThatThrownBy(service::maximumReservationDurationMinutes)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("The maximum reservation duration rule is not initialized.");
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void readsThePersistedSlaAvailabilityTarget() {
    when(repository.findSlaAvailabilityTargetPercent()).thenReturn(Optional.of(95L));

    assertThat(service.slaAvailabilityTargetPercent()).isEqualTo(95);
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void initializesTheSlaAvailabilityTargetWhenItDoesNotExist() {
    when(repository.lockSlaAvailabilityTargetPercent()).thenReturn(Optional.empty());

    service.initializeSlaAvailabilityTargetPercent(95L);

    verify(repository).insertSlaAvailabilityTargetPercent(95L);
    verify(repository, never()).updateSlaAvailabilityTargetPercent(95L);
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void updatesThePersistedSlaAvailabilityTargetWhenTheConfigurationChanges() {
    when(repository.lockSlaAvailabilityTargetPercent()).thenReturn(Optional.of(95L));

    service.initializeSlaAvailabilityTargetPercent(90L);

    verify(repository).updateSlaAvailabilityTargetPercent(90L);
    verify(repository, never()).insertSlaAvailabilityTargetPercent(90L);
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void leavesThePersistedSlaAvailabilityTargetWhenTheConfigurationIsUnchanged() {
    when(repository.lockSlaAvailabilityTargetPercent()).thenReturn(Optional.of(95L));

    service.initializeSlaAvailabilityTargetPercent(95L);

    verify(repository, never()).insertSlaAvailabilityTargetPercent(95L);
    verify(repository, never()).updateSlaAvailabilityTargetPercent(95L);
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void failsClearlyWhenTheSlaTargetHasNotBeenInitialized() {
    when(repository.findSlaAvailabilityTargetPercent()).thenReturn(Optional.empty());

    assertThatThrownBy(service::slaAvailabilityTargetPercent)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("The SLA availability target rule is not initialized.");
  }
}
