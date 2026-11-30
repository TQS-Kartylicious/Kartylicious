package pt.ua.kartylicious.faults;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.faults.port.FaultRepository;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@ExtendWith(MockitoExtension.class)
class FaultServiceTest {
  private static final String KART_ID = "kart-1";
  private static final UUID USER_ID = UUID.randomUUID();
  private static final UUID TICKET_ID = UUID.randomUUID();
  private static final UUID TECHNICIAN_ID = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");

  @Mock private FaultRepository faults;
  @Mock private HubRepository hubs;
  @Mock private UserAccountRepository users;
  private FaultService service;

  @BeforeEach
  void setUp() {
    service = new FaultService(faults, hubs, Clock.fixed(NOW, ZoneOffset.UTC), users, 24);
  }

  @Test
  @Requirement("KARTY-39")
  void normalReportPersistsDetailsWithoutFlaggingTheKartOrOpeningATicket() {
    when(hubs.lockKartById(KART_ID)).thenReturn(Optional.of(
        new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false)));

    service.report(KART_ID, USER_ID, FaultReport.Category.NORMAL, "  Clean the seat  ");

    var report = ArgumentCaptor.forClass(FaultReport.class);
    verify(faults).saveReport(report.capture());
    assertThat(report.getValue()).isEqualTo(new FaultReport(
        report.getValue().id(), KART_ID, USER_ID, FaultReport.Category.NORMAL, "Clean the seat", NOW));
    verify(hubs).lockKartById(KART_ID);
    verifyNoMoreInteractions(hubs, faults);
  }

  @Test
  @Requirement("KARTY-39")
  void criticalReportFlagsTheKartAndOpensAnUrgentTicketLinkedToTheReport() {
    when(hubs.reportCriticalFault(KART_ID)).thenReturn(true);

    service.report(KART_ID, USER_ID, FaultReport.Category.CRITICAL, "Brake jam");

    var report = ArgumentCaptor.forClass(FaultReport.class);
    var ticket = ArgumentCaptor.forClass(MaintenanceTicket.class);
    verify(hubs).reportCriticalFault(KART_ID);
    verify(faults).saveReport(report.capture());
    verify(faults).saveTicket(ticket.capture());
    assertThat(report.getValue().category()).isEqualTo(FaultReport.Category.CRITICAL);
    assertThat(ticket.getValue()).isEqualTo(new MaintenanceTicket(
        ticket.getValue().id(),
        report.getValue().id(),
        KART_ID,
        "URGENT",
        "Open",
        NOW,
        "Brake jam",
        NOW.plusSeconds(24 * 60 * 60),
        null,
        null,
        null));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   ", "\t"})
  @Requirement("KARTY-39")
  void invalidDescriptionsDoNotTouchFleetOrReports(String description) {
    assertThatThrownBy(() -> service.report(KART_ID, USER_ID, FaultReport.Category.CRITICAL, description))
        .isInstanceOf(InvalidFaultReportException.class)
        .hasMessage("Describe the issue");
    verifyNoInteractions(hubs, faults);
  }

  @Test
  @Requirement("KARTY-39")
  void missingCategoryIsRejectedBeforeAnyChanges() {
    assertThatThrownBy(() -> service.report(KART_ID, USER_ID, null, "Brake jam"))
        .isInstanceOf(InvalidFaultReportException.class)
        .hasMessage("Select a category");
    verifyNoInteractions(hubs, faults);
  }

  @Test
  @Requirement("KARTY-39")
  void nonexistentKartDoesNotGenerateAReportOrTicket() {
    assertThatThrownBy(
            () -> service.report(KART_ID, USER_ID, FaultReport.Category.CRITICAL, "Brake jam"))
        .isInstanceOf(FaultKartNotFoundException.class);
    verifyNoInteractions(faults);
  }

  @Test
  @Requirement("KARTY-51")
  void createsAnOpenTicketWithAnSlaDeadlineForAValidPriority() {
    when(hubs.lockKartById(KART_ID)).thenReturn(Optional.of(availableKart()));

    var ticket = service.createTicket(KART_ID, "  Brake needs repair  ", "normal");

    assertThat(ticket.kartId()).isEqualTo(KART_ID);
    assertThat(ticket.priority()).isEqualTo("NORMAL");
    assertThat(ticket.status()).isEqualTo("Open");
    assertThat(ticket.openedAt()).isEqualTo(NOW);
    assertThat(ticket.problemDescription()).isEqualTo("Brake needs repair");
    assertThat(ticket.slaDeadline()).isEqualTo(NOW.plusSeconds(24 * 60 * 60));
    assertThat(ticket.assignedTechnicianId()).isNull();
    verify(faults).saveTicket(ticket);
    verify(hubs).lockKartById(KART_ID);
    verify(hubs, never()).reportCriticalFault(KART_ID);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   ", "\t"})
  @Requirement("KARTY-51")
  void rejectsATicketWithoutAProblemDescription(String description) {
    assertThatThrownBy(() -> service.createTicket(KART_ID, description, "NORMAL"))
        .isInstanceOf(InvalidMaintenanceTicketException.class)
        .hasMessage("Problem description is required.");

    verifyNoInteractions(faults, hubs);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"URGENT", "invalid", "LOWEST", " "})
  @Requirement("KARTY-51")
  void rejectsPrioritiesOutsideTheSupportedSet(String priority) {
    assertThatThrownBy(() -> service.createTicket(KART_ID, "Brake needs repair", priority))
        .isInstanceOf(InvalidMaintenanceTicketException.class)
        .hasMessage("Select a valid priority.");

    verifyNoInteractions(faults, hubs);
  }

  @ParameterizedTest
  @ValueSource(strings = {"LOW", "NORMAL", "HIGH"})
  @Requirement("KARTY-51")
  void nonCriticalTicketsDoNotBlockTheKart(String priority) {
    when(hubs.lockKartById(KART_ID)).thenReturn(Optional.of(availableKart()));

    var ticket = service.createTicket(KART_ID, "Inspect the lights", priority);

    assertThat(ticket.status()).isEqualTo("Open");
    verify(faults).saveTicket(ticket);
    verify(hubs).lockKartById(KART_ID);
    verify(hubs, never()).reportCriticalFault(any());
  }

  @Test
  @Requirement("KARTY-51")
  void criticalTicketBlocksTheKartAndOpensACriticalMaintenanceTicket() {
    when(hubs.reportCriticalFault(KART_ID)).thenReturn(true);

    var ticket = service.createTicket(KART_ID, "Brake failure", "CRITICAL");

    assertThat(ticket.priority()).isEqualTo("CRITICAL");
    assertThat(ticket.status()).isEqualTo("Open");
    assertThat(ticket.slaDeadline()).isEqualTo(NOW.plusSeconds(24 * 60 * 60));
    verify(hubs).reportCriticalFault(KART_ID);
    verify(hubs, never()).lockKartById(any());
    verify(faults).saveTicket(ticket);
  }

  @Test
  @Requirement("KARTY-51")
  void assignsAnOpenTicketToAnActiveServiceOperator() {
    var openTicket = openTicket();
    var technician =
        new UserAccount(
            TECHNICIAN_ID, "technician", "technician@example.com", "hash", UserRole.OPERATOR);
    when(faults.findTicket(TICKET_ID)).thenReturn(Optional.of(openTicket));
    when(users.findById(TECHNICIAN_ID)).thenReturn(Optional.of(technician));

    var assigned = service.assignTicket(TICKET_ID, TECHNICIAN_ID);

    assertThat(assigned.status()).isEqualTo("Assigned");
    assertThat(assigned.assignedTechnicianId()).isEqualTo(TECHNICIAN_ID);
    assertThat(assigned.slaDeadline()).isEqualTo(openTicket.slaDeadline());
    verify(faults).updateTicket(assigned);
  }

  @ParameterizedTest
  @EnumSource(value = UserRole.class, names = {"ADMIN", "END_USER", "MUNICIPAL_WORKER"})
  @Requirement("KARTY-51")
  void rejectsAssignmentToUsersWhoAreNotServiceOperators(UserRole role) {
    var openTicket = openTicket();
    var user = new UserAccount(TECHNICIAN_ID, "user", "user@example.com", "hash", role);
    when(faults.findTicket(TICKET_ID)).thenReturn(Optional.of(openTicket));
    when(users.findById(TECHNICIAN_ID)).thenReturn(Optional.of(user));

    assertThatThrownBy(() -> service.assignTicket(TICKET_ID, TECHNICIAN_ID))
        .isInstanceOf(InvalidTechnicianException.class)
        .hasMessage("Select an active Service Operator as the technician.");

    verify(faults, never()).updateTicket(any());
  }

  private Kart availableKart() {
    return new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false);
  }

  private MaintenanceTicket openTicket() {
    return new MaintenanceTicket(
        TICKET_ID,
        null,
        KART_ID,
        "HIGH",
        "Open",
        NOW,
        "Brake needs repair",
        NOW.plusSeconds(24 * 60 * 60),
        null,
        null,
        null);
  }
}
