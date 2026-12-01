package pt.ua.kartylicious.faults;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MaintenanceTicketTest {
  @Test
  @Requirement("KARTY-51")
  void shortConstructorCreatesAnUnassignedTicketWithTheDefaultSla() {
    var openedAt = Instant.parse("2099-01-01T10:00:00Z");
    var ticket = new MaintenanceTicket(
        UUID.randomUUID(), UUID.randomUUID(), "kart-1", "HIGH", "Open", openedAt);

    assertThat(ticket.openedAt()).isEqualTo(openedAt);
    assertThat(ticket.slaDeadline()).isEqualTo(openedAt.plusSeconds(24 * 60 * 60));
    assertThat(ticket.problemDescription()).isNull();
    assertThat(ticket.assignedTechnicianId()).isNull();
    assertThat(ticket.closedAt()).isNull();
    assertThat(ticket.resolutionDescription()).isNull();
  }
}
