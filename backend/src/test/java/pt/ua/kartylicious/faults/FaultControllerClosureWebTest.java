package pt.ua.kartylicious.faults;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.kartylicious.auth.JwtConfiguration;
import pt.ua.kartylicious.auth.SecurityConfiguration;
import pt.ua.kartylicious.faults.port.FaultRepository;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@WebMvcTest(FaultController.class)
@Import({SecurityConfiguration.class, JwtConfiguration.class, FaultService.class})
class FaultControllerClosureWebTest {
  private static final String KART_ID = "kart-1";
  private static final UUID TICKET_ID = UUID.fromString("10000000-0000-0000-0000-000000000052");
  private static final UUID ASSIGNEE_ID = UUID.fromString("20000000-0000-0000-0000-000000000052");
  private static final UUID OTHER_OPERATOR_ID =
      UUID.fromString("30000000-0000-0000-0000-000000000052");
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtEncoder jwtEncoder;
  @MockitoBean private FaultRepository faults;
  @MockitoBean private HubRepository hubs;
  @MockitoBean private UserAccountRepository users;
  @MockitoBean private Clock clock;

  @BeforeEach
  void setUp() {
    lenient().when(hubs.lockKartById(KART_ID)).thenReturn(Optional.of(availableKart()));
  }

  @Test
  @Requirement("KARTY-52")
  void assignedOperatorClosesAssignedTicketThroughApiAndReceivesTrimmedResult() throws Exception {
    when(clock.instant()).thenReturn(NOW);
    when(faults.findTicket(TICKET_ID)).thenReturn(Optional.of(assignedTicket()));
    when(faults.hasUnresolvedTickets(KART_ID)).thenReturn(true);
    var authorization = bearer(ASSIGNEE_ID, UserRole.OPERATOR);

    mockMvc
        .perform(
            patch("/api/maintenance-tickets/{ticketId}", TICKET_ID)
                .header("Authorization", authorization)
                .contentType("application/json")
                .content("{\"resolutionDescription\":\"  Replaced brake cable  \"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value("Maintenance ticket closed successfully."))
        .andExpect(jsonPath("$.ticket.status").value("Closed"))
        .andExpect(jsonPath("$.ticket.resolutionDescription").value("Replaced brake cable"))
        .andExpect(jsonPath("$.ticket.closedAt").isNotEmpty());

    verify(faults).updateTicket(any(MaintenanceTicket.class));
    verify(hubs, never()).completeMaintenance(any());
  }

  @Test
  @Requirement("KARTY-52")
  void nonAssigneeReceivesForbiddenBeforeResolutionValidation() throws Exception {
    when(faults.findTicket(TICKET_ID)).thenReturn(Optional.of(assignedTicket()));

    mockMvc
        .perform(
            patch("/api/maintenance-tickets/{ticketId}", TICKET_ID)
                .header("Authorization", bearer(OTHER_OPERATOR_ID, UserRole.OPERATOR))
                .contentType("application/json")
                .content("{\"resolutionDescription\":\"   \"}"))
        .andExpect(status().isForbidden());

    verify(faults, never()).updateTicket(any());
    verify(hubs, never()).completeMaintenance(any());
  }

  @Test
  @Requirement("KARTY-52")
  void blankResolutionReturnsTheExactRequiredMessage() throws Exception {
    when(faults.findTicket(TICKET_ID)).thenReturn(Optional.of(assignedTicket()));

    mockMvc
        .perform(
            patch("/api/maintenance-tickets/{ticketId}", TICKET_ID)
                .header("Authorization", bearer(ASSIGNEE_ID, UserRole.OPERATOR))
                .contentType("application/json")
                .content("{\"resolutionDescription\":\"   \"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Resolution description is required."));

    verify(faults, never()).updateTicket(any());
    verify(hubs, never()).completeMaintenance(any());
  }

  @Test
  @Requirement("KARTY-52")
  void alreadyClosedTicketReturnsTheExactRequiredMessage() throws Exception {
    when(faults.findTicket(TICKET_ID)).thenReturn(Optional.of(closedTicket()));

    mockMvc
        .perform(
            patch("/api/maintenance-tickets/{ticketId}", TICKET_ID)
                .header("Authorization", bearer(ASSIGNEE_ID, UserRole.OPERATOR))
                .contentType("application/json")
                .content("{\"resolutionDescription\":\"Fixed again\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Maintenance ticket is already closed."));

    verify(faults, never()).updateTicket(any());
    verify(hubs, never()).completeMaintenance(any());
  }

  private String bearer(UUID userId, UserRole role) {
    when(users.findById(userId))
        .thenReturn(Optional.of(
            new UserAccount(
                userId, "closure-" + userId, "closure-" + userId + "@example.test", "unused", role)));
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("kartylicious-test")
            .subject(userId.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(300))
            .claim("role", role.name())
            .build();
    return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
  }

  private Kart availableKart() {
    return new Kart(
        KART_ID, "Blue kart", 84, KartStatus.AVAILABLE, true, false);
  }

  private MaintenanceTicket assignedTicket() {
    return new MaintenanceTicket(
        TICKET_ID,
        null,
        KART_ID,
        "HIGH",
        "Assigned",
        NOW,
        "Brake needs repair",
        NOW.plusSeconds(24 * 60 * 60),
        ASSIGNEE_ID,
        null,
        null);
  }

  private MaintenanceTicket closedTicket() {
    return new MaintenanceTicket(
        TICKET_ID,
        null,
        KART_ID,
        "HIGH",
        "Closed",
        NOW,
        "Brake needs repair",
        NOW.plusSeconds(24 * 60 * 60),
        ASSIGNEE_ID,
        NOW.minusSeconds(60),
        "Replaced brake cable");
  }
}
