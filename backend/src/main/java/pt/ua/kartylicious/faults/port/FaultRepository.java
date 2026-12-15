package pt.ua.kartylicious.faults.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.ua.kartylicious.faults.FaultReport;
import pt.ua.kartylicious.faults.MaintenanceTicket;

public interface FaultRepository {
  void saveReport(FaultReport report);

  void saveTicket(MaintenanceTicket ticket);

  List<FaultReport> findReports();

  List<MaintenanceTicket> findTickets();

  /** Returns tickets opened or closed within the half-open period. */
  List<MaintenanceTicket> findTicketsOpenedOrClosedBetween(
      Instant fromInclusive, Instant toExclusive);

  Optional<MaintenanceTicket> findTicket(UUID ticketId);

  void updateTicket(MaintenanceTicket ticket);

  boolean hasUnresolvedTickets(String kartId);
}
