package pt.ua.kartylicious.faults;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import tools.jackson.databind.JsonNode;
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
  @Autowired private PaymentPort paymentPort;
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
    jdbcTemplate.update("delete from ride_settlements");
    jdbcTemplate.update("delete from payment_operations");
    jdbcTemplate.update("delete from payment_authorization_generations");
    jdbcTemplate.update("delete from payment_attempts");
    jdbcTemplate.update("delete from payment_instruments");
    jdbcTemplate.update("delete from payment_customers");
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
    configurePaymentMethod(endUserId);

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

  @Test
  @Requirement("KARTY-52")
  void assignedOperatorClosesTicketAndPersistsTrimmedResolutionAndCompletionDate()
      throws Exception {
    var assignee = createUser("closure-assignee", UserRole.OPERATOR);
    var creator = createUser("closure-creator", UserRole.OPERATOR);
    var ticketId =
        createAssignedTicket(creator, assignee, "Critical brake failure", "CRITICAL");

    closeTicket(assignee, ticketId, "  Replaced brake cable  ")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value("Maintenance ticket closed successfully."))
        .andExpect(jsonPath("$.ticket.status").value("Closed"))
        .andExpect(jsonPath("$.ticket.resolutionDescription").value("Replaced brake cable"))
        .andExpect(jsonPath("$.ticket.closedAt").isNotEmpty())
        .andExpect(jsonPath("$.ticket.assignedTechnicianId").value(assignee.toString()));

    var persisted = ticketFromList(creator, ticketId);
    assertThat(persisted.path("status").asText()).isEqualTo("Closed");
    assertThat(persisted.path("resolutionDescription").asText())
        .isEqualTo("Replaced brake cable");
    assertThat(persisted.path("closedAt").asText()).isNotBlank();
    assertThat(kartStatus()).isEqualTo("AVAILABLE");
    assertThat(criticalFault()).isFalse();
  }

  @Test
  @Requirement("KARTY-52")
  void anotherServiceOperatorCannotCloseTheAssignedTicket() throws Exception {
    var assignee = createUser("closure-owner", UserRole.OPERATOR);
    var otherOperator = createUser("closure-other", UserRole.OPERATOR);
    var creator = createUser("closure-creator-for-other", UserRole.OPERATOR);
    var ticketId =
        createAssignedTicket(creator, assignee, "Critical steering failure", "CRITICAL");

    closeTicket(otherOperator, ticketId, "Tried to close")
        .andExpect(status().isForbidden());

    var persisted = ticketFromList(creator, ticketId);
    assertThat(persisted.path("status").asText()).isEqualTo("Assigned");
    assertThat(persisted.path("resolutionDescription").isNull()
            || persisted.path("resolutionDescription").asText().isBlank())
        .isTrue();
    assertThat(persisted.path("closedAt").isNull()
            || persisted.path("closedAt").asText().isBlank())
        .isTrue();
    assertThat(kartStatus()).isEqualTo("IN_MAINTENANCE");
  }

  @Test
  @Requirement("KARTY-52")
  void blankResolutionReturnsTheRequiredMessageAndKeepsTheTicketAssigned()
      throws Exception {
    var assignee = createUser("closure-blank-assignee", UserRole.OPERATOR);
    var creator = createUser("closure-blank-creator", UserRole.OPERATOR);
    var ticketId = createAssignedTicket(creator, assignee, "Critical brake failure", "CRITICAL");

    closeTicket(assignee, ticketId, "   ")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Resolution description is required."));

    var persisted = ticketFromList(creator, ticketId);
    assertThat(persisted.path("status").asText()).isEqualTo("Assigned");
    assertThat(persisted.path("closedAt").isNull()
            || persisted.path("closedAt").asText().isBlank())
        .isTrue();
  }

  @Test
  @Requirement("KARTY-52")
  void repeatClosureReturnsAlreadyClosedMessageBeforeBlankValidation() throws Exception {
    var assignee = createUser("closure-repeat-assignee", UserRole.OPERATOR);
    var creator = createUser("closure-repeat-creator", UserRole.OPERATOR);
    var ticketId = createAssignedTicket(creator, assignee, "Critical brake failure", "CRITICAL");
    closeTicket(assignee, ticketId, "Replaced brake cable").andExpect(status().isOk());
    var closedAt = ticketFromList(creator, ticketId).path("closedAt").asText();

    closeTicket(assignee, ticketId, " ")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Maintenance ticket is already closed."));

    var persisted = ticketFromList(creator, ticketId);
    assertThat(persisted.path("status").asText()).isEqualTo("Closed");
    assertThat(persisted.path("resolutionDescription").asText())
        .isEqualTo("Replaced brake cable");
    assertThat(persisted.path("closedAt").asText()).isEqualTo(closedAt);
  }

  @Test
  @Requirement("KARTY-52")
  void closingOneCriticalTicketKeepsTheKartUnavailableWhileAnotherTicketIsUnresolved()
      throws Exception {
    var assignee = createUser("closure-multi-assignee", UserRole.OPERATOR);
    var creator = createUser("closure-multi-creator", UserRole.OPERATOR);
    var endUserId = createUser("closure-multi-rider", UserRole.END_USER);
    var ticketId = createAssignedTicket(creator, assignee, "Critical brake failure", "CRITICAL");
    createTicket(creator, KART_ID, "Critical steering failure", "CRITICAL")
        .andExpect(status().isCreated());

    closeTicket(assignee, ticketId, "Replaced brake cable").andExpect(status().isOk());

    assertThat(ticketFromList(creator, ticketId).path("status").asText()).isEqualTo("Closed");
    assertThat(kartStatus()).isEqualTo("IN_MAINTENANCE");
    assertThat(criticalFault()).isTrue();
    mockMvc.perform(
            post("/api/bookings")
                .header("Authorization", bearer(endUserToken(endUserId, "END_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bookingJson()))
        .andExpect(status().isConflict());
  }

  @Test
  @Requirement("KARTY-52")
  void finalTicketClosureKeepsKartLowBatteryWhenChargeIsBelowMinimum() throws Exception {
    var assignee = createUser("closure-battery19-assignee", UserRole.OPERATOR);
    var creator = createUser("closure-battery19-creator", UserRole.OPERATOR);
    var endUserId = createUser("closure-battery19-rider", UserRole.END_USER);
    configureKart(19, true);
    var ticketId = createAssignedTicket(creator, assignee, "Critical brake failure", "CRITICAL");

    closeTicket(assignee, ticketId, "Replaced brake cable").andExpect(status().isOk());

    assertThat(kartStatus()).isEqualTo("LOW_BATTERY");
    assertThat(criticalFault()).isFalse();
    mockMvc.perform(
            post("/api/bookings")
                .header("Authorization", bearer(endUserToken(endUserId, "END_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bookingJson()))
        .andExpect(status().isConflict());
  }

  @Test
  @Requirement("KARTY-52")
  void finalTicketClosureReturnsKartAtMinimumChargeToService() throws Exception {
    var assignee = createUser("closure-battery20-assignee", UserRole.OPERATOR);
    var creator = createUser("closure-battery20-creator", UserRole.OPERATOR);
    var endUserId = createUser("closure-battery20-rider", UserRole.END_USER);
    configurePaymentMethod(endUserId);
    configureKart(20, true);
    var ticketId = createAssignedTicket(creator, assignee, "Critical brake failure", "CRITICAL");

    closeTicket(assignee, ticketId, "Replaced brake cable").andExpect(status().isOk());

    assertThat(kartStatus()).isEqualTo("AVAILABLE");
    assertThat(criticalFault()).isFalse();
    mockMvc.perform(
            post("/api/bookings")
                .header("Authorization", bearer(endUserToken(endUserId, "END_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bookingJson()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value("Booking confirmed."));
  }

  @Test
  @Requirement("KARTY-52")
  void finalTicketClosureKeepsDeactivatedKartUnavailable() throws Exception {
    var assignee = createUser("closure-inactive-assignee", UserRole.OPERATOR);
    var creator = createUser("closure-inactive-creator", UserRole.OPERATOR);
    var endUserId = createUser("closure-inactive-rider", UserRole.END_USER);
    var ticketId = createAssignedTicket(creator, assignee, "Critical brake failure", "CRITICAL");
    jdbcTemplate.update(
        "update karts set active = false, status = 'IN_MAINTENANCE' where id = ?", KART_ID);

    closeTicket(assignee, ticketId, "Replaced brake cable").andExpect(status().isOk());

    assertThat(kartStatus()).isEqualTo("INACTIVE");
    assertThat(criticalFault()).isFalse();
    mockMvc.perform(
            post("/api/bookings")
                .header("Authorization", bearer(endUserToken(endUserId, "END_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bookingJson()))
        .andExpect(status().isConflict());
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

  private UUID createAssignedTicket(
      UUID creator, UUID assignee, String problemDescription, String priority) throws Exception {
    var created =
        createTicket(creator, KART_ID, problemDescription, priority)
            .andExpect(status().isCreated())
            .andReturn();
    var ticketId =
        UUID.fromString(
            jsonMapper
                .readTree(created.getResponse().getContentAsString())
                .path("ticket")
                .path("id")
                .asText());

    mockMvc
        .perform(
            put("/api/maintenance-tickets/{ticketId}/assignment", ticketId)
                .header("Authorization", operatorBearer(creator))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"technicianId\":\"" + assignee + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ticket.status").value("Assigned"))
        .andExpect(jsonPath("$.ticket.assignedTechnicianId").value(assignee.toString()));
    return ticketId;
  }

  private org.springframework.test.web.servlet.ResultActions closeTicket(
      UUID operatorId, UUID ticketId, String resolutionDescription) throws Exception {
    return mockMvc.perform(
        patch("/api/maintenance-tickets/{ticketId}", ticketId)
            .header("Authorization", operatorBearer(operatorId))
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                jsonMapper.writeValueAsString(
                    java.util.Map.of("resolutionDescription", resolutionDescription))));
  }

  private JsonNode ticketFromList(UUID operatorId, UUID ticketId) throws Exception {
    var response =
        mockMvc
            .perform(
                get("/api/maintenance-tickets")
                    .header("Authorization", operatorBearer(operatorId)))
            .andExpect(status().isOk())
            .andReturn();
    for (var ticket : jsonMapper.readTree(response.getResponse().getContentAsString())) {
      if (ticketId.toString().equals(ticket.path("id").asText())) {
        return ticket;
      }
    }
    throw new AssertionError("Maintenance ticket not found in list: " + ticketId);
  }

  private void configureKart(int batteryLevel, boolean active) {
    jdbcTemplate.update(
        "update karts set status = 'AVAILABLE', active = ?, critical_fault = false, "
            + "battery_level = ?, locked = true where id = ?",
        active,
        batteryLevel,
        KART_ID);
  }

  private void configurePaymentMethod(UUID userId) {
    var session = paymentPort.createSetupSession(userId);
    paymentPort.completeSetup(userId, session.setupIntentId()).orElseThrow();
  }

  private boolean criticalFault() {
    return Boolean.TRUE.equals(
        jdbcTemplate.queryForObject(
            "select critical_fault from karts where id = ?", Boolean.class, KART_ID));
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
