package pt.ua.kartylicious.faults;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("Layer1")
class MaintenanceTicketPersistenceIT {
  private static final String HUB_ID = "central-square";
  private static final String KART_ID = "K-101";

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine");

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private UserAccountRepository userAccountRepository;
  private final JsonMapper jsonMapper = JsonMapper.builder().build();

  @DynamicPropertySource
  static void registerDatabaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
  }

  @BeforeEach
  void resetMaintenanceState() {
    jdbcTemplate.update("delete from payment_settlements");
    jdbcTemplate.update("delete from payment_authorizations");
    jdbcTemplate.update("delete from rides");
    jdbcTemplate.update("delete from bookings");
    jdbcTemplate.update("delete from maintenance_tickets");
    jdbcTemplate.update("delete from fault_reports");
    jdbcTemplate.update("update karts set status = 'AVAILABLE' where id = ?", KART_ID);
    jdbcTemplate.update(
        "update karts set active = true, critical_fault = false, battery_level = 84, locked = true "
            + "where id = ?",
        KART_ID);
  }

  @Test
  @Requirement("KARTY-51")
  void createsAndPersistsAnOpenTicketWithAnSlaDeadline() throws Exception {
    var operatorId = createUser("ticket-creator", UserRole.OPERATOR);

    var result =
        createTicket(operatorId, KART_ID, "Brake needs repair", "HIGH")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.message").value("Maintenance ticket created successfully."))
            .andExpect(jsonPath("$.ticket.kartId").value(KART_ID))
            .andExpect(jsonPath("$.ticket.problemDescription").value("Brake needs repair"))
            .andExpect(jsonPath("$.ticket.priority").value("HIGH"))
            .andExpect(jsonPath("$.ticket.status").value("Open"))
            .andReturn();

    var ticket = jsonMapper.readTree(result.getResponse().getContentAsString()).path("ticket");
    var openedAt = Instant.parse(ticket.path("openedAt").asText());
    var deadline = Instant.parse(ticket.path("slaDeadline").asText());
    assertThat(deadline).isEqualTo(openedAt.plusSeconds(24 * 60 * 60));

    var listedTickets =
        mockMvc
            .perform(
                get("/api/maintenance-tickets")
                    .header("Authorization", operatorBearer(operatorId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(ticket.path("id").asText()))
            .andExpect(jsonPath("$[0].status").value("Open"))
            .andReturn();
    var persistedTicket =
        jsonMapper.readTree(listedTickets.getResponse().getContentAsString()).get(0);
    var persistedOpenedAt = Instant.parse(persistedTicket.path("openedAt").asText());
    assertThat(Instant.parse(persistedTicket.path("slaDeadline").asText()))
        .isEqualTo(persistedOpenedAt.plusSeconds(24 * 60 * 60));
    assertThat(countRows("maintenance_tickets")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-51")
  void rejectsTicketWithoutProblemDescriptionAndReturnsTheRequiredMessage() throws Exception {
    var operatorId = createUser("ticket-no-description", UserRole.OPERATOR);

    createTicket(operatorId, KART_ID, "  ", "NORMAL")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Problem description is required."));

    assertThat(countRows("maintenance_tickets")).isZero();
  }

  @Test
  @Requirement("KARTY-51")
  void assignsAnOpenTicketToAnActiveServiceOperatorAndPersistsTheAssignment() throws Exception {
    var serviceOperator = createUser("ticket-technician", UserRole.OPERATOR);
    var ticketCreator = createUser("ticket-assignment-creator", UserRole.OPERATOR);
    var ticketResponse =
        createTicket(ticketCreator, KART_ID, "Inspect brake cable", "NORMAL")
            .andExpect(status().isCreated())
            .andReturn();
    var ticketId =
        UUID.fromString(
            jsonMapper.readTree(ticketResponse.getResponse().getContentAsString())
                .path("ticket")
                .path("id")
                .asText());

    mockMvc.perform(
            put("/api/maintenance-tickets/{ticketId}/assignment", ticketId)
                .header("Authorization", operatorBearer(ticketCreator))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"technicianId\":\"" + serviceOperator + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value("Maintenance ticket assigned successfully."))
        .andExpect(jsonPath("$.ticket.status").value("Assigned"))
        .andExpect(jsonPath("$.ticket.assignedTechnicianId").value(serviceOperator.toString()));

    mockMvc
        .perform(
            get("/api/maintenance-tickets")
                .header("Authorization", operatorBearer(ticketCreator)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(ticketId.toString()))
        .andExpect(jsonPath("$[0].status").value("Assigned"))
        .andExpect(jsonPath("$[0].assignedTechnicianId").value(serviceOperator.toString()));
    assertThat(
            jdbcTemplate.queryForObject(
                "select assigned_technician_id from maintenance_tickets where id = ?",
                UUID.class,
                ticketId))
        .isEqualTo(serviceOperator);
  }

  @Test
  @Requirement("KARTY-51")
  void criticalTicketPutsKartInMaintenanceAndRejectsNewReservations() throws Exception {
    var operatorId = createUser("critical-ticket-operator", UserRole.OPERATOR);
    var endUserId = createUser("critical-ticket-rider", UserRole.END_USER);

    createTicket(operatorId, KART_ID, "Steering failure", "CRITICAL")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.ticket.priority").value("CRITICAL"))
        .andExpect(jsonPath("$.ticket.status").value("Open"));

    assertThat(kartStatus()).isEqualTo("IN_MAINTENANCE");
    assertThat(
            jdbcTemplate.queryForObject(
                "select critical_fault from karts where id = ?", Boolean.class, KART_ID))
        .isTrue();
    mockMvc.perform(
            post("/api/bookings")
                .header("Authorization", bearer(endUserToken(endUserId, "END_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bookingJson()))
        .andExpect(status().isConflict());
    assertThat(countRows("bookings")).isZero();
  }

  @Test
  @Requirement("KARTY-51")
  void normalTicketDoesNotBlockTheKartFromReservations() throws Exception {
    var operatorId = createUser("normal-ticket-operator", UserRole.OPERATOR);
    var endUserId = createUser("normal-ticket-rider", UserRole.END_USER);

    createTicket(operatorId, KART_ID, "Clean the seat", "NORMAL")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.ticket.status").value("Open"));

    assertThat(kartStatus()).isEqualTo("AVAILABLE");
    mockMvc.perform(
            post("/api/bookings")
                .header("Authorization", bearer(endUserToken(endUserId, "END_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bookingJson()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value("Booking confirmed."));
    assertThat(countRows("bookings where status = 'ACTIVE'")).isEqualTo(1);
  }

  private org.springframework.test.web.servlet.ResultActions createTicket(
      UUID operatorId, String kartId, String problemDescription, String priority) throws Exception {
    return mockMvc.perform(
        post("/api/maintenance-tickets")
            .header("Authorization", operatorBearer(operatorId))
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"kartId":"%s","problemDescription":"%s","priority":"%s"}
                """
                    .formatted(kartId, problemDescription, priority)));
  }

  private UUID createUser(String name, UserRole role) {
    var id = UUID.randomUUID();
    var username =
        "k51-" + name.substring(0, Math.min(name.length(), 12)) + "-" + id;
    userAccountRepository.save(
        new UserAccount(
            id,
            username,
            "k51-" + id + "@example.test",
            "not-used",
            role));
    return id;
  }

  private String operatorBearer(UUID userId) {
    return bearer(endUserToken(userId, "OPERATOR"));
  }

  private String endUserToken(UUID userId, String role) {
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("kartylicious-test")
            .subject(userId.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(300))
            .claim("role", role)
            .build();
    return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
  }

  private String bearer(String token) {
    return "Bearer " + token;
  }

  private String bookingJson() {
    var startsAt = Instant.parse("2099-01-01T10:10:00Z");
    var endsAt = Instant.parse("2099-01-01T10:30:00Z");
    return """
        {"hubId":"%s","kartId":"%s","startsAt":"%s","endsAt":"%s"}
        """
        .formatted(HUB_ID, KART_ID, startsAt, endsAt);
  }

  private String kartStatus() {
    return jdbcTemplate.queryForObject(
        "select status from karts where id = ?", String.class, KART_ID);
  }

  private int countRows(String tableExpression) {
    return jdbcTemplate.queryForObject("select count(*) from " + tableExpression, Integer.class);
  }
}
