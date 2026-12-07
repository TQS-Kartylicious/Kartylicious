package pt.ua.kartylicious.faults;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class FaultController {
  private final FaultService faults;

  public FaultController(FaultService faults) {
    this.faults = faults;
  }

  @PostMapping("/fault-reports")
  @PreAuthorize("hasRole('END_USER')")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, String> report(@RequestBody ReportRequest request, @AuthenticationPrincipal Jwt jwt) {
    faults.report(request.kartId(), UUID.fromString(jwt.getSubject()), request.category(), request.description());
    return Map.of("message", "Report submitted");
  }

  @GetMapping("/fault-reports")
  @PreAuthorize("hasRole('OPERATOR')")
  public List<FaultReport> reports() {
    return faults.reports();
  }

  @GetMapping("/maintenance-tickets")
  @PreAuthorize("hasRole('OPERATOR')")
  public List<MaintenanceTicket> tickets() {
    return faults.tickets();
  }

  @PostMapping("/maintenance-tickets")
  @PreAuthorize("hasRole('OPERATOR')")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, Object> createTicket(@RequestBody MaintenanceTicketRequest request) {
    var ticket = faults.createTicket(request.kartId(), request.problemDescription(), request.priority());
    return Map.of("message", "Maintenance ticket created successfully.", "ticket", ticket);
  }

  @PutMapping("/maintenance-tickets/{ticketId}/assignment")
  @PreAuthorize("hasRole('OPERATOR')")
  public Map<String, Object> assignTicket(
      @PathVariable UUID ticketId, @RequestBody AssignmentRequest request) {
    var ticket = faults.assignTicket(ticketId, request.technicianId());
    return Map.of("message", "Maintenance ticket assigned successfully.", "ticket", ticket);
  }

  @PatchMapping("/maintenance-tickets/{ticketId}")
  @PreAuthorize("hasRole('OPERATOR')")
  public Map<String, Object> closeTicket(
      @PathVariable UUID ticketId,
      @RequestBody CloseTicketRequest request,
      @AuthenticationPrincipal Jwt jwt) {
    var ticket =
        faults.closeTicket(
            ticketId, UUID.fromString(jwt.getSubject()), request.resolutionDescription());
    return Map.of("message", "Maintenance ticket closed successfully.", "ticket", ticket);
  }

  @GetMapping("/maintenance-technicians")
  @PreAuthorize("hasRole('OPERATOR')")
  public List<TechnicianResponse> technicians() {
    return faults.technicians().stream()
        .map(technician -> new TechnicianResponse(technician.id(), technician.username()))
        .toList();
  }

  @ExceptionHandler(InvalidFaultReportException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalid(InvalidFaultReportException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(FaultKartNotFoundException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  public Map<String, String> notFound(FaultKartNotFoundException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(InvalidMaintenanceTicketException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalidTicket(InvalidMaintenanceTicketException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(MaintenanceTicketNotFoundException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  public Map<String, String> ticketNotFound(MaintenanceTicketNotFoundException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(InvalidTechnicianException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalidTechnician(InvalidTechnicianException exception) {
    return Map.of("message", exception.getMessage());
  }

  @ExceptionHandler(MaintenanceTicketForbiddenException.class)
  @ResponseStatus(HttpStatus.FORBIDDEN)
  public Map<String, String> forbiddenTicket(MaintenanceTicketForbiddenException exception) {
    return Map.of("message", exception.getMessage());
  }

  public record ReportRequest(String kartId, FaultReport.Category category, String description) {}

  public record MaintenanceTicketRequest(String kartId, String problemDescription, String priority) {}

  public record AssignmentRequest(UUID technicianId) {}

  public record CloseTicketRequest(String resolutionDescription) {}

  public record TechnicianResponse(UUID id, String username) {}
}
