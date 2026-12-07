package pt.ua.kartylicious.faults;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.faults.port.FaultRepository;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@Service
public class FaultService {
  private static final long DEFAULT_SLA_HOURS = 24;
  private static final List<String> TICKET_PRIORITIES = List.of("LOW", "NORMAL", "HIGH", "CRITICAL");
  private final FaultRepository faults;
  private final HubRepository hubs;
  private final Clock clock;
  private final UserAccountRepository users;
  private final long slaHours;

  public FaultService(FaultRepository faults, HubRepository hubs, Clock clock) {
    this(faults, hubs, clock, null, DEFAULT_SLA_HOURS);
  }

  @Autowired
  public FaultService(
      FaultRepository faults,
      HubRepository hubs,
      Clock clock,
      UserAccountRepository users,
      @Value("${maintenance.sla-hours:24}") long slaHours) {
    this.faults = faults;
    this.hubs = hubs;
    this.clock = clock;
    this.users = users;
    if (slaHours < 1) {
      throw new IllegalArgumentException("Maintenance SLA hours must be positive.");
    }
    this.slaHours = slaHours;
  }

  @Transactional
  public void report(String kartId, UUID userId, FaultReport.Category category, String description) {
    if (description == null || description.isBlank()) {
      throw new InvalidFaultReportException("Describe the issue");
    }
    if (category == null) {
      throw new InvalidFaultReportException("Select a category");
    }
    if (kartId == null || kartId.isBlank()) {
      throw new InvalidFaultReportException("Select a mini-kart");
    }

    boolean critical = category == FaultReport.Category.CRITICAL;
    boolean kartExists =
        critical ? hubs.reportCriticalFault(kartId) : hubs.lockKartById(kartId).isPresent();
    if (!kartExists) {
      throw new FaultKartNotFoundException();
    }

    var now = clock.instant();
    var report = new FaultReport(UUID.randomUUID(), kartId, userId, category, description.strip(), now);
    faults.saveReport(report);
    if (critical) {
      openUrgentTicket(report, now);
    }
  }

  @Transactional
  public void reportCriticalTelemetry(String kartId, Instant observedAt) {
    var report = new FaultReport(
        UUID.randomUUID(), kartId, null, FaultReport.Category.CRITICAL,
        "Critical fault reported by fleet telemetry", observedAt);
    faults.saveReport(report);
    openUrgentTicket(report, clock.instant());
  }

  private void openUrgentTicket(FaultReport report, Instant openedAt) {
    faults.saveTicket(new MaintenanceTicket(
        UUID.randomUUID(),
        report.id(),
        report.kartId(),
        "URGENT",
        "Open",
        openedAt,
        report.description(),
        slaDeadline(openedAt),
        null,
        null,
        null));
  }

  @Transactional
  public MaintenanceTicket createTicket(String kartId, String problemDescription, String priority) {
    if (problemDescription == null || problemDescription.isBlank()) {
      throw new InvalidMaintenanceTicketException("Problem description is required.");
    }
    if (problemDescription.strip().length() > 2000) {
      throw new InvalidMaintenanceTicketException("Problem description must be 2000 characters or fewer.");
    }
    if (kartId == null || kartId.isBlank()) {
      throw new InvalidMaintenanceTicketException("Select a mini-kart.");
    }
    String normalizedPriority = priority == null ? "" : priority.strip().toUpperCase();
    if (!TICKET_PRIORITIES.contains(normalizedPriority)) {
      throw new InvalidMaintenanceTicketException("Select a valid priority.");
    }

    boolean kartExists =
        normalizedPriority.equals("CRITICAL")
            ? hubs.reportCriticalFault(kartId)
            : hubs.lockKartById(kartId).isPresent();
    if (!kartExists) {
      throw new FaultKartNotFoundException();
    }

    var openedAt = clock.instant();
    var ticket = new MaintenanceTicket(
        UUID.randomUUID(),
        null,
        kartId,
        normalizedPriority,
        "Open",
        openedAt,
        problemDescription.strip(),
        slaDeadline(openedAt),
        null,
        null,
        null);
    faults.saveTicket(ticket);
    return ticket;
  }

  @Transactional
  public MaintenanceTicket assignTicket(UUID ticketId, UUID technicianId) {
    var ticket = faults.findTicket(ticketId).orElseThrow(MaintenanceTicketNotFoundException::new);
    if (!ticket.status().equalsIgnoreCase("Open")) {
      throw new InvalidMaintenanceTicketException("Only open maintenance tickets can be assigned.");
    }
    var technician =
        users == null || technicianId == null ? null : users.findById(technicianId).orElse(null);
    if (technician == null || !technician.active() || technician.role() != UserRole.OPERATOR) {
      throw new InvalidTechnicianException();
    }

    var assigned = new MaintenanceTicket(
        ticket.id(),
        ticket.reportId(),
        ticket.kartId(),
        ticket.priority(),
        "Assigned",
        ticket.openedAt(),
        ticket.problemDescription(),
        ticket.slaDeadline(),
        technician.id(),
        ticket.closedAt(),
        ticket.resolutionDescription());
    faults.updateTicket(assigned);
    return assigned;
  }

  @Transactional
  public MaintenanceTicket closeTicket(
      UUID ticketId, UUID operatorId, String resolutionDescription) {
    var ticket = faults.findTicket(ticketId).orElseThrow(MaintenanceTicketNotFoundException::new);
    if (ticket.status().equalsIgnoreCase("Closed")) {
      throw new InvalidMaintenanceTicketException("Maintenance ticket is already closed.");
    }
    if (!ticket.status().equalsIgnoreCase("Assigned")) {
      throw new InvalidMaintenanceTicketException("Only assigned maintenance tickets can be closed.");
    }
    if (operatorId == null || !operatorId.equals(ticket.assignedTechnicianId())) {
      throw new MaintenanceTicketForbiddenException();
    }
    if (resolutionDescription == null || resolutionDescription.isBlank()) {
      throw new InvalidMaintenanceTicketException("Resolution description is required.");
    }
    if (resolutionDescription.strip().length() > 2000) {
      throw new InvalidMaintenanceTicketException(
          "Resolution description must be 2000 characters or fewer.");
    }

    hubs.lockKartById(ticket.kartId());
    var closedAt = clock.instant();
    var closed = new MaintenanceTicket(
        ticket.id(),
        ticket.reportId(),
        ticket.kartId(),
        ticket.priority(),
        "Closed",
        ticket.openedAt(),
        ticket.problemDescription(),
        ticket.slaDeadline(),
        ticket.assignedTechnicianId(),
        closedAt,
        resolutionDescription.strip());
    faults.updateTicket(closed);

    if (!faults.hasUnresolvedTickets(ticket.kartId())) {
      hubs.completeMaintenance(ticket.kartId());
    }
    return closed;
  }

  @Transactional(readOnly = true)
  public List<UserAccount> technicians() {
    return users == null ? List.of() : users.findActiveByRole(UserRole.OPERATOR);
  }

  private Instant slaDeadline(Instant openedAt) {
    return openedAt.plus(Duration.ofHours(slaHours));
  }

  @Transactional(readOnly = true)
  public List<FaultReport> reports() {
    return faults.findReports();
  }

  @Transactional(readOnly = true)
  public List<MaintenanceTicket> tickets() {
    return faults.findTickets();
  }
}

class InvalidFaultReportException extends RuntimeException {
  InvalidFaultReportException(String message) {
    super(message);
  }
}

class FaultKartNotFoundException extends RuntimeException {
  FaultKartNotFoundException() {
    super("Mini-kart not found.");
  }
}

class InvalidMaintenanceTicketException extends RuntimeException {
  InvalidMaintenanceTicketException(String message) {
    super(message);
  }
}

class MaintenanceTicketNotFoundException extends RuntimeException {
  MaintenanceTicketNotFoundException() {
    super("Maintenance ticket not found.");
  }
}

class MaintenanceTicketForbiddenException extends RuntimeException {
  MaintenanceTicketForbiddenException() {
    super("Only the assigned Service Operator can close this maintenance ticket.");
  }
}

class InvalidTechnicianException extends RuntimeException {
  InvalidTechnicianException() {
    super("Select an active Service Operator as the technician.");
  }
}
