package pt.ua.kartylicious.faults.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.faults.FaultReport;
import pt.ua.kartylicious.faults.MaintenanceTicket;

@ExtendWith(MockitoExtension.class)
class JpaFaultRepositoryAdapterTest {
  private static final UUID ID = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");
  @Mock private EntityManager entities;
  @Mock private TypedQuery<JpaFaultReport> reportQuery;
  @Mock private TypedQuery<JpaMaintenanceTicket> ticketQuery;
  @Mock private TypedQuery<Long> countQuery;
  private JpaFaultRepositoryAdapter adapter;

  @BeforeEach
  void setUp() {
    adapter = new JpaFaultRepositoryAdapter(entities);
  }

  @Test
  @Requirement("KARTY-39")
  void persistsReportsAndMapsOrderedReportResults() {
    var report = new FaultReport(ID, "kart-1", null, FaultReport.Category.CRITICAL, "Brake", NOW);
    var entity = new JpaFaultReport(report);
    when(entities.createQuery(
        "select r from JpaFaultReport r order by r.reportedAt desc", JpaFaultReport.class))
        .thenReturn(reportQuery);
    when(reportQuery.getResultList()).thenReturn(List.of(entity));

    adapter.saveReport(report);

    var persisted = ArgumentCaptor.forClass(JpaFaultReport.class);
    verify(entities).persist(persisted.capture());
    assertThat(persisted.getValue().toReport()).isEqualTo(report);
    assertThat(adapter.findReports()).containsExactly(report);
  }

  @Test
  @Requirement("KARTY-51")
  void persistsTicketsAndMapsOrderedTicketResults() {
    var ticket = ticket("Open");
    var entity = new JpaMaintenanceTicket(ticket);
    when(entities.createQuery(
        "select t from JpaMaintenanceTicket t order by t.openedAt desc", JpaMaintenanceTicket.class))
        .thenReturn(ticketQuery);
    when(ticketQuery.getResultList()).thenReturn(List.of(entity));

    adapter.saveTicket(ticket);

    var persisted = ArgumentCaptor.forClass(JpaMaintenanceTicket.class);
    verify(entities).persist(persisted.capture());
    assertThat(persisted.getValue().toTicket()).isEqualTo(ticket);
    assertThat(adapter.findTickets()).containsExactly(ticket);
  }

  @Test
  @Requirement("KARTY-51")
  void locksTicketAndUpdatesItsMutableLifecycleFields() {
    var entity = new JpaMaintenanceTicket(ticket("Open"));
    when(entities.find(
        org.mockito.ArgumentMatchers.eq(JpaMaintenanceTicket.class),
        org.mockito.ArgumentMatchers.eq(ID),
        org.mockito.ArgumentMatchers.eq(LockModeType.PESSIMISTIC_WRITE)))
        .thenReturn(entity);
    when(entities.find(JpaMaintenanceTicket.class, ID)).thenReturn(entity);

    assertThat(adapter.findTicket(ID)).contains(ticket("Open"));
    var assigned = new MaintenanceTicket(
        ID, null, "kart-1", "HIGH", "Assigned", NOW, "Brake", NOW.plusSeconds(86400),
        UUID.randomUUID(), null, null);
    adapter.updateTicket(assigned);

    assertThat(entity.toTicket()).isEqualTo(assigned);
  }

  @Test
  @Requirement("KARTY-51")
  void reportsWhetherAnOpenOrAssignedTicketExistsForTheKart() {
    when(entities.createQuery(
        "select count(t) from JpaMaintenanceTicket t "
            + "where t.kartId = :kartId and upper(t.status) in ('OPEN', 'ASSIGNED')",
        Long.class))
        .thenReturn(countQuery);
    when(countQuery.setParameter("kartId", "kart-1")).thenReturn(countQuery);
    when(countQuery.getSingleResult()).thenReturn(1L, 0L);

    assertThat(adapter.hasUnresolvedTickets("kart-1")).isTrue();
    assertThat(adapter.hasUnresolvedTickets("kart-1")).isFalse();
    verify(countQuery, org.mockito.Mockito.times(2)).setParameter("kartId", "kart-1");
  }

  @Test
  @Requirement("KARTY-51")
  void returnsEmptyWhenLockedTicketDoesNotExist() {
    when(entities.find(
        org.mockito.ArgumentMatchers.eq(JpaMaintenanceTicket.class),
        org.mockito.ArgumentMatchers.eq(ID),
        org.mockito.ArgumentMatchers.eq(LockModeType.PESSIMISTIC_WRITE)))
        .thenReturn(null);

    assertThat(adapter.findTicket(ID)).isEmpty();
  }

  private MaintenanceTicket ticket(String status) {
    return new MaintenanceTicket(
        ID, null, "kart-1", "HIGH", status, NOW, "Brake", NOW.plusSeconds(86400), null, null, null);
  }
}
