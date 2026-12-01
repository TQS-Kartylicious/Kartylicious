package pt.ua.kartylicious.faults;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public record MaintenanceTicket(
    UUID id,
    UUID reportId,
    String kartId,
    String priority,
    String status,
    Instant openedAt,
    String problemDescription,
    Instant slaDeadline,
    UUID assignedTechnicianId,
    Instant closedAt,
    String resolutionDescription) {

  private static final Duration DEFAULT_SLA = Duration.ofHours(24);

  public MaintenanceTicket(
      UUID id, UUID reportId, String kartId, String priority, String status, Instant openedAt) {
    this(
        id,
        reportId,
        kartId,
        priority,
        status,
        openedAt,
        null,
        openedAt.plus(DEFAULT_SLA),
        null,
        null,
        null);
  }
}
