package pt.ua.kartylicious.faults;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;

@ExtendWith(MockitoExtension.class)
class FaultControllerTest {
  private static final UUID USER_ID = UUID.randomUUID();
  private static final UUID TICKET_ID = UUID.randomUUID();
  private static final UUID TECHNICIAN_ID = UUID.randomUUID();

  @Mock private FaultService faults;
  private FaultController controller;

  @BeforeEach
  void setUp() {
    controller = new FaultController(faults);
  }

  @Test
  @Requirement("KARTY-39")
  void reportUsesAuthenticatedSubjectAndReturnsConfirmation() {
    var jwt = Jwt.withTokenValue("token").header("alg", "none").subject(USER_ID.toString()).build();

    assertThat(controller.report(
        new FaultController.ReportRequest("kart-1", FaultReport.Category.NORMAL, "Loose seat"), jwt))
        .containsEntry("message", "Report submitted");

    verify(faults).report("kart-1", USER_ID, FaultReport.Category.NORMAL, "Loose seat");
  }

  @Test
  @Requirement("KARTY-51")
  void delegatesTicketOperationsAndMapsTechnicianResponses() {
    var ticket = new MaintenanceTicket(
        TICKET_ID, null, "kart-1", "HIGH", "Open", Instant.parse("2099-01-01T10:00:00Z"));
    var technician = new UserAccount(
        TECHNICIAN_ID, "tech", "tech@example.test", "hash", UserRole.OPERATOR);
    when(faults.reports()).thenReturn(List.of());
    when(faults.tickets()).thenReturn(List.of(ticket));
    when(faults.createTicket("kart-1", "Brake check", "HIGH")).thenReturn(ticket);
    when(faults.assignTicket(TICKET_ID, TECHNICIAN_ID)).thenReturn(ticket);
    when(faults.closeTicket(TICKET_ID, "Fixed brake")).thenReturn(ticket);
    when(faults.technicians()).thenReturn(List.of(technician));

    assertThat(controller.reports()).isEmpty();
    assertThat(controller.tickets()).containsExactly(ticket);
    assertThat(controller.createTicket(
        new FaultController.MaintenanceTicketRequest("kart-1", "Brake check", "HIGH")))
        .containsEntry("ticket", ticket);
    assertThat(controller.assignTicket(
        TICKET_ID, new FaultController.AssignmentRequest(TECHNICIAN_ID)))
        .containsEntry("ticket", ticket);
    assertThat(controller.closeTicket(
        TICKET_ID, new FaultController.CloseTicketRequest("Fixed brake")))
        .containsEntry("ticket", ticket);
    assertThat(controller.technicians())
        .containsExactly(new FaultController.TechnicianResponse(TECHNICIAN_ID, "tech"));
  }

  @Test
  @Requirement("KARTY-39")
  void mapsDomainFailuresToMessageBodies() {
    assertThat(controller.invalid(new InvalidFaultReportException("Describe the issue")))
        .isEqualTo(Map.of("message", "Describe the issue"));
    assertThat(controller.notFound(new FaultKartNotFoundException()))
        .isEqualTo(Map.of("message", "Mini-kart not found."));
    assertThat(controller.invalidTicket(new InvalidMaintenanceTicketException("Invalid ticket")))
        .isEqualTo(Map.of("message", "Invalid ticket"));
    assertThat(controller.ticketNotFound(new MaintenanceTicketNotFoundException()))
        .isEqualTo(Map.of("message", "Maintenance ticket not found."));
    assertThat(controller.invalidTechnician(new InvalidTechnicianException()))
        .isEqualTo(Map.of("message", "Select an active Service Operator as the technician."));
  }
}
