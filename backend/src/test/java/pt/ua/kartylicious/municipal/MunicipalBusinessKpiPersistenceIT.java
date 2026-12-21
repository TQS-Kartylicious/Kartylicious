package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import pt.ua.kartylicious.municipal.persistence.MunicipalRulesInitializer;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class MunicipalBusinessKpiPersistenceIT {

  private static final String KPIS = "/api/municipal/business-kpis";
  private static final String SLA_TARGET_RULE = "sla-availability-target-percent";

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine");

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private UserAccountRepository users;
  @Autowired private MunicipalRulesService rules;
  @Autowired private MunicipalRulesInitializer initializer;

  @DynamicPropertySource
  static void registerDatabaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
  }

  @BeforeEach
  void resetKpiState() {
    jdbc.update("delete from stripe_webhook_events");
    jdbc.update("delete from ride_settlements");
    jdbc.update("delete from payment_operations");
    jdbc.update("delete from payment_authorization_generations");
    jdbc.update("delete from payment_attempts");
    jdbc.update("delete from payment_instruments");
    jdbc.update("delete from payment_customers");
    jdbc.update("delete from rides");
    jdbc.update("delete from bookings");
    jdbc.update("delete from maintenance_tickets");
    jdbc.update("delete from fault_reports");
    jdbc.update("update municipal_rules set rule_value = 95 where rule_key = ?", SLA_TARGET_RULE);
    jdbc.update(
        "update karts set active = true, critical_fault = false, battery_level = 84, "
            + "locked = true, status = 'AVAILABLE'");
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR15"})
  void returnsPeriodKpisFromPersistedRidesAndTickets() throws Exception {
    insertRide(
        Instant.parse("2026-11-01T20:00:00Z"),
        Instant.parse("2026-11-02T02:00:00Z"),
        "COMPLETED");
    insertRide(Instant.parse("2026-11-02T12:00:00Z"), null, "ACTIVE");
    insertTicket(
        Instant.parse("2026-11-02T08:00:00Z"), Instant.parse("2026-11-02T14:00:00Z"));
    insertTicket(Instant.parse("2026-11-02T09:00:00Z"), null);
    insertTicket(
        Instant.parse("2026-10-30T08:00:00Z"), Instant.parse("2026-11-10T14:00:00Z"));
    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-03")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.startDate").value("2026-11-02"))
        .andExpect(jsonPath("$.endDate").value("2026-11-03"))
        .andExpect(jsonPath("$.hasData").value(true))
        .andExpect(jsonPath("$.message").value(nullValue()))
        .andExpect(jsonPath("$.utilizationPercent").value(7.2))
        .andExpect(jsonPath("$.usesPerDay").value(0.5))
        .andExpect(jsonPath("$.averageRepairTimeHours").value(6.0))
        .andExpect(jsonPath("$.availabilityPercent").value(100.0))
        .andExpect(jsonPath("$.slaTargetPercent").value(95))
        .andExpect(jsonPath("$.slaMet").value(true))
        .andExpect(jsonPath("$.fleetSize").value(11))
        .andExpect(jsonPath("$.availableKarts").value(11));
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR15"})
  void returnsTheExactEmptyStateMessageWhenNoTripsOrTicketsExist() throws Exception {
    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasData").value(false))
        .andExpect(jsonPath("$.message").value("No data available for this period."))
        .andExpect(jsonPath("$.utilizationPercent").value(nullValue()))
        .andExpect(jsonPath("$.usesPerDay").value(nullValue()))
        .andExpect(jsonPath("$.averageRepairTimeHours").value(nullValue()))
        .andExpect(jsonPath("$.availabilityPercent").value(100.0))
        .andExpect(jsonPath("$.slaMet").value(true));
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void doesNotCountARideThatOnlyTouchesThePeriodStartBoundary() throws Exception {
    insertRide(
        Instant.parse("2026-11-01T20:00:00Z"),
        Instant.parse("2026-11-02T00:00:00Z"),
        "COMPLETED");

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasData").value(false))
        .andExpect(jsonPath("$.message").value("No data available for this period."));
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void includesAZeroDurationRideStartingAtTheFirstInstant() throws Exception {
    insertRide(
        Instant.parse("2026-11-02T00:00:00Z"),
        Instant.parse("2026-11-02T00:00:00Z"),
        "COMPLETED");

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasData").value(true))
        .andExpect(jsonPath("$.message").value(nullValue()))
        .andExpect(jsonPath("$.utilizationPercent").value(0.0))
        .andExpect(jsonPath("$.usesPerDay").value(1.0));
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void excludesTicketsThatAreNotInAClosedStatus() throws Exception {
    insertTicket(
        "Open", Instant.parse("2026-11-02T08:00:00Z"), Instant.parse("2026-11-02T10:00:00Z"));
    insertTicket(
        "Assigned", Instant.parse("2026-11-02T08:00:00Z"), Instant.parse("2026-11-02T12:00:00Z"));
    insertTicket(
        "Closed", Instant.parse("2026-11-02T08:00:00Z"), Instant.parse("2026-11-02T11:00:00Z"));

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasData").value(true))
        .andExpect(jsonPath("$.averageRepairTimeHours").value(3.0));
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR15"})
  void countsOnlyKartsWithAvailableStatusForSlaAvailability() throws Exception {
    jdbc.update("update karts set status = 'RESERVED' where id = 'K-101'");

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.availableKarts").value(10))
        .andExpect(jsonPath("$.fleetSize").value(11))
        .andExpect(jsonPath("$.availabilityPercent").value(90.91))
        .andExpect(jsonPath("$.slaMet").value(false));
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void returnsAvailableMetricsAndNAForMissingSources() throws Exception {
    insertTicket(
        Instant.parse("2026-11-02T08:00:00Z"), Instant.parse("2026-11-02T12:00:00Z"));

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasData").value(true))
        .andExpect(jsonPath("$.averageRepairTimeHours").value(4.0))
        .andExpect(jsonPath("$.utilizationPercent").value(nullValue()))
        .andExpect(jsonPath("$.usesPerDay").value(nullValue()));
  }

  @Test
  @Requirement({"KARTY-45", "BR12"})
  void rejectsAnInvalidPeriodWithTheRequiredMessage() throws Exception {
    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-03")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("The end date must be after the start date."));
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void reconcilesThePersistedSlaAvailabilityTargetWithConfiguration() throws Exception {
    assertThat(rules.slaAvailabilityTargetPercent()).isEqualTo(95);

    jdbc.update("update municipal_rules set rule_value = 100 where rule_key = ?", SLA_TARGET_RULE);
    initializer.run(new DefaultApplicationArguments());
    assertThat(rules.slaAvailabilityTargetPercent()).isEqualTo(95);

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.slaTargetPercent").value(95))
        .andExpect(jsonPath("$.availabilityPercent").value(100.0))
        .andExpect(jsonPath("$.slaMet").value(true));

    jdbc.update("update karts set status = 'LOW_BATTERY', battery_level = 19 where id = 'K-101'");
    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.availabilityPercent").value(90.91))
        .andExpect(jsonPath("$.slaTargetPercent").value(95))
        .andExpect(jsonPath("$.slaMet").value(false));
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR12"})
  void onlyMunicipalWorkersMayReadBusinessKpis() throws Exception {
    mockMvc
        .perform(
            get(KPIS).param("startDate", "2026-11-02").param("endDate", "2026-11-02"))
        .andExpect(status().isUnauthorized());

    for (var role : List.of(UserRole.END_USER, UserRole.OPERATOR, UserRole.ADMIN)) {
      mockMvc
          .perform(
              get(KPIS)
                  .param("startDate", "2026-11-02")
                  .param("endDate", "2026-11-02")
                  .header("Authorization", bearer(role)))
          .andExpect(status().isForbidden());
    }

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-02")
                .param("endDate", "2026-11-02")
                .header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk());
  }

  private void insertRide(Instant startedAt, Instant endedAt, String status) {
    jdbc.update(
        "insert into rides (id, user_id, hub_id, kart_id, started_at, ended_at, status) "
            + "values (?, ?, ?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "central-square",
        "K-101",
        Timestamp.from(startedAt),
        endedAt == null ? null : Timestamp.from(endedAt),
        status);
  }

  private void insertTicket(Instant openedAt, Instant closedAt) {
    insertTicket(closedAt == null ? "Open" : "Closed", openedAt, closedAt);
  }

  private void insertTicket(String status, Instant openedAt, Instant closedAt) {
    jdbc.update(
        "insert into maintenance_tickets "
            + "(id, report_id, kart_id, priority, status, opened_at, closed_at) "
            + "values (?, ?, ?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "K-101",
        "NORMAL",
        status,
        Timestamp.from(openedAt),
        closedAt == null ? null : Timestamp.from(closedAt));
  }

  private String bearer(UserRole role) {
    var id = UUID.randomUUID();
    users.save(
        new UserAccount(id, "karty-45-" + id, "karty-45-" + id + "@example.com", "not-used", role));
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("kartylicious-test")
            .subject(id.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(300))
            .claim("role", role.name())
            .build();
    return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
  }
}
