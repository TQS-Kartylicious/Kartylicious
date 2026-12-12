package pt.ua.kartylicious.faults.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import pt.ua.kartylicious.faults.FaultReport;
import pt.ua.kartylicious.faults.MaintenanceTicket;
import pt.ua.kartylicious.faults.port.FaultRepository;

@Repository
public class JpaFaultRepositoryAdapter implements FaultRepository {
  private final EntityManager entityManager;

  public JpaFaultRepositoryAdapter(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @Override
  public void saveReport(FaultReport report) {
    entityManager.persist(new JpaFaultReport(report));
  }

  @Override
  public void saveTicket(MaintenanceTicket ticket) {
    entityManager.persist(new JpaMaintenanceTicket(ticket));
  }

  @Override
  public List<FaultReport> findReports() {
    return entityManager
        .createQuery("select r from JpaFaultReport r order by r.reportedAt desc", JpaFaultReport.class)
        .getResultList().stream()
        .map(JpaFaultReport::toReport)
        .toList();
  }

  @Override
  public List<MaintenanceTicket> findTickets() {
    return entityManager
        .createQuery(
            "select t from JpaMaintenanceTicket t order by t.openedAt desc", JpaMaintenanceTicket.class)
        .getResultList().stream()
        .map(JpaMaintenanceTicket::toTicket)
        .toList();
  }

  @Override
  public List<MaintenanceTicket> findTicketsOpenedOrClosedBetween(
      Instant fromInclusive, Instant toExclusive) {
    return entityManager
        .createQuery(
            "select t from JpaMaintenanceTicket t "
                + "where (t.openedAt >= :fromInclusive and t.openedAt < :toExclusive) "
                + "or (t.closedAt >= :fromInclusive and t.closedAt < :toExclusive) "
                + "order by t.openedAt",
            JpaMaintenanceTicket.class)
        .setParameter("fromInclusive", fromInclusive)
        .setParameter("toExclusive", toExclusive)
        .getResultList().stream()
        .map(JpaMaintenanceTicket::toTicket)
        .toList();
  }

  @Override
  public Optional<MaintenanceTicket> findTicket(UUID ticketId) {
    return Optional.ofNullable(
            entityManager.find(JpaMaintenanceTicket.class, ticketId, LockModeType.PESSIMISTIC_WRITE))
        .map(JpaMaintenanceTicket::toTicket);
  }

  @Override
  public void updateTicket(MaintenanceTicket ticket) {
    entityManager.find(JpaMaintenanceTicket.class, ticket.id()).update(ticket);
  }

  @Override
  public boolean hasUnresolvedTickets(String kartId) {
    return entityManager.createQuery(
            "select count(t) from JpaMaintenanceTicket t "
                + "where t.kartId = :kartId and upper(t.status) in ('OPEN', 'ASSIGNED')",
            Long.class)
        .setParameter("kartId", kartId)
        .getSingleResult() > 0;
  }
}
