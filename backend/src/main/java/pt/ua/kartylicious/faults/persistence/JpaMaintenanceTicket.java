package pt.ua.kartylicious.faults.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import pt.ua.kartylicious.faults.MaintenanceTicket;

@Entity
@Table(name = "maintenance_tickets")
class JpaMaintenanceTicket {
  @Id private UUID id;
  @Column(unique = true) private UUID reportId;
  @Column(nullable = false) private String kartId;
  @Column(nullable = false) private String priority;
  @Column(nullable = false) private String status;
  @Column(nullable = false) private Instant openedAt;
  @Column(length = 2000)
  private String problemDescription;
  private Instant slaDeadline;
  private UUID assignedTechnicianId;
  private Instant closedAt;
  @Column(length = 2000) private String resolutionDescription;

  protected JpaMaintenanceTicket() {}

  JpaMaintenanceTicket(MaintenanceTicket ticket) {
    id = ticket.id();
    reportId = ticket.reportId();
    kartId = ticket.kartId();
    priority = ticket.priority();
    status = ticket.status();
    openedAt = ticket.openedAt();
    problemDescription = ticket.problemDescription();
    slaDeadline = ticket.slaDeadline();
    assignedTechnicianId = ticket.assignedTechnicianId();
    closedAt = ticket.closedAt();
    resolutionDescription = ticket.resolutionDescription();
  }

  MaintenanceTicket toTicket() {
    return new MaintenanceTicket(
        id,
        reportId,
        kartId,
        priority,
        status,
        openedAt,
        problemDescription,
        slaDeadline,
        assignedTechnicianId,
        closedAt,
        resolutionDescription);
  }

  void update(MaintenanceTicket ticket) {
    status = ticket.status();
    assignedTechnicianId = ticket.assignedTechnicianId();
    closedAt = ticket.closedAt();
    resolutionDescription = ticket.resolutionDescription();
  }
}
