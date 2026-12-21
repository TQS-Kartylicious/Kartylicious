package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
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
import pt.ua.kartylicious.KartyliciousApplication;
import pt.ua.kartylicious.bookings.port.BookingRepository;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.hubs.FleetManagementService;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.municipal.persistence.MunicipalRulesInitializer;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class MunicipalRulesPersistenceIT {

  private static final String MAXIMUM_RESERVATION_DURATION_RULE =
      "maximum-reservation-duration-minutes";

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine");

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private UserAccountRepository users;
  @Autowired private PaymentPort payments;
  @Autowired private BookingRepository bookings;
  @Autowired private MunicipalRulesService rules;
  @Autowired private MunicipalHubService municipalHubs;
  @Autowired private MunicipalRulesInitializer initializer;
  @Autowired private FleetManagementService fleet;
  @Autowired private HubRepository hubs;

  @DynamicPropertySource
  static void registerDatabaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
  }

  @BeforeEach
  void resetMunicipalState() {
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
    jdbc.update(
        "update municipal_rules set rule_value = 60 where rule_key = ?",
        MAXIMUM_RESERVATION_DURATION_RULE);
    jdbc.update(
        "update karts set hub_id = 'central-square', active = true, critical_fault = false, "
            + "battery_level = 84, locked = true, status = 'AVAILABLE' where id in ('K-101', 'K-102')");
  }

  @Test
  @Requirement({"KARTY-44", "BR3", "BR13"})
  void appliesAnUpdatedRuleImmediatelyToNewBookingsAndLeavesExistingReservationsUnchanged()
      throws Exception {
    var rider = createUser(UserRole.END_USER);
    configurePaymentMethod(rider);
    var riderToken = bearer(rider);
    var municipalToken = bearer(createUser(UserRole.MUNICIPAL_WORKER));

    book(riderToken, "K-101", 10, 70).andExpect(status().isOk());
    var existing = bookings.findActiveByUser(rider).getFirst();
    var existingEnd = existing.endsAt();

    mockMvc
        .perform(
            put("/api/municipal/rules")
                .header("Authorization", municipalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"maximumReservationDurationMinutes\":30}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value("Rule updated."));
    mockMvc
        .perform(get("/api/municipal/rules").header("Authorization", municipalToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.maximumReservationDurationMinutes").value(30));

    book(riderToken, "K-102", 80, 111)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Maximum permitted rental duration: 30 minutes"));
    book(riderToken, "K-102", 80, 110).andExpect(status().isOk());

    var unchanged = bookings.findById(existing.id()).orElseThrow();
    assertThat(unchanged.endsAt()).isEqualTo(existingEnd);
    assertThat(unchanged.endsAt()).isEqualTo(existing.startsAt().plus(60, ChronoUnit.MINUTES));
  }

  @Test
  @Requirement("KARTY-44")
  void keepsTheUpdatedRuleWhenTheApplicationInitializesAgain() throws Exception {
    var municipalToken = bearer(createUser(UserRole.MUNICIPAL_WORKER));
    mockMvc
        .perform(
            put("/api/municipal/rules")
                .header("Authorization", municipalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"maximumReservationDurationMinutes\":45}"))
        .andExpect(status().isOk());

    initializer.run(new DefaultApplicationArguments());

    assertThat(rules.maximumReservationDurationMinutes()).isEqualTo(45);
    assertThat(
            jdbc.queryForObject(
                "select rule_value from municipal_rules where rule_key = ?",
                Long.class,
                MAXIMUM_RESERVATION_DURATION_RULE))
        .isEqualTo(45);
  }

  @Test
  @Requirement("KARTY-44")
  void keepsTheUpdatedRuleAcrossAnApplicationContextReload() throws Exception {
    var municipalToken = bearer(createUser(UserRole.MUNICIPAL_WORKER));
    mockMvc
        .perform(
            put("/api/municipal/rules")
                .header("Authorization", municipalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"maximumReservationDurationMinutes\":40}"))
        .andExpect(status().isOk());

    try (var reloaded =
        new SpringApplicationBuilder(KartyliciousApplication.class)
            .web(WebApplicationType.SERVLET)
            .properties(
                "server.port=0",
                "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "spring.datasource.username=" + POSTGRES.getUsername(),
                "spring.datasource.password=" + POSTGRES.getPassword(),
                "spring.jpa.hibernate.ddl-auto=update",
                "jwt.secret=test-only-secret-not-for-production-0123456789",
                "reservation.expiry.enabled=false",
                "fleet.mqtt.enabled=false")
            .run()) {
      assertThat(
              reloaded.getBean(MunicipalRulesService.class).maximumReservationDurationMinutes())
          .isEqualTo(40);
    }
  }

  @Test
  @Requirement({"KARTY-44", "BR6"})
  void capacityCannotBeConfiguredBelowTheCurrentOccupancy() {
    var hub = fleet.registerHub("Capacity hub", "Synthetic location", 3);
    var firstKart = fleet.registerKart("capacity-kart", hub.id());
    var secondKart = fleet.registerKart("capacity-kart-2", hub.id());

    assertThat(municipalHubs.updateCapacity(hub.id(), 2).capacity()).isEqualTo(2);
    assertThatThrownBy(() -> municipalHubs.updateCapacity(hub.id(), 1))
        .isInstanceOf(MunicipalRulesExceptions.Conflict.class)
        .hasMessage("Capacity cannot be lower than the number of karts currently parked.");
    assertThatThrownBy(() -> municipalHubs.updateCapacity(hub.id(), 0))
        .isInstanceOf(MunicipalRulesExceptions.Invalid.class)
        .hasMessage("The value must be a positive number.");

    var persisted = hubs.findById(hub.id()).orElseThrow();
    assertThat(persisted.capacity()).isEqualTo(2);
    assertThat(persisted.occupancy()).isEqualTo(2);
    assertThat(persisted.karts())
        .extracting(kartDetails -> kartDetails.id())
        .containsExactlyInAnyOrder(firstKart.id(), secondKart.id());
  }

  @Test
  @Requirement({"KARTY-44", "BR6"})
  void concurrentCapacityChangesAndKartRegistrationNeverBreakTheOccupancyInvariant()
      throws Exception {
    var hub = fleet.registerHub("Concurrent hub", "Synthetic location", 2);
    fleet.registerKart("concurrent-first", hub.id());
    var capacityUpdate =
        (Callable<String>)
            () -> {
              try {
                municipalHubs.updateCapacity(hub.id(), 1);
                return "capacity";
              } catch (MunicipalRulesExceptions.Conflict conflict) {
                return "capacity rejected";
              }
            };
    var registration =
        (Callable<String>)
            () -> {
              try {
                fleet.registerKart("concurrent-second", hub.id());
                return "kart";
              } catch (RuntimeException conflict) {
                return "kart rejected";
              }
            };

    var outcomes = concurrently(capacityUpdate, registration);

    assertThat(outcomes).filteredOn(outcome -> outcome.endsWith("rejected")).hasSize(1);
    assertThat(outcomes)
        .allSatisfy(
            outcome ->
                assertThat(outcome)
                    .isIn("capacity", "capacity rejected", "kart", "kart rejected"));
    var persisted = hubs.findById(hub.id()).orElseThrow();
    assertThat((long) persisted.capacity()).isGreaterThanOrEqualTo(persisted.occupancy());
  }

  @Test
  @Requirement({"KARTY-44", "BR12"})
  void onlyMunicipalWorkersMayUseTheMunicipalEndpoints() throws Exception {
    mockMvc.perform(get("/api/municipal/rules")).andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/municipal/hubs")).andExpect(status().isUnauthorized());

    for (var role : List.of(UserRole.END_USER, UserRole.OPERATOR, UserRole.ADMIN)) {
      var token = bearer(createUser(role));
      mockMvc
          .perform(get("/api/municipal/rules").header("Authorization", token))
          .andExpect(status().isForbidden());
      mockMvc
          .perform(get("/api/municipal/hubs").header("Authorization", token))
          .andExpect(status().isForbidden());
      mockMvc
          .perform(
              put("/api/municipal/rules")
                  .header("Authorization", token)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"maximumReservationDurationMinutes\":30}"))
          .andExpect(status().isForbidden());
    }

    var municipalToken = bearer(createUser(UserRole.MUNICIPAL_WORKER));
    mockMvc
        .perform(get("/api/municipal/rules").header("Authorization", municipalToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.maximumReservationDurationMinutes").value(60));
    mockMvc
        .perform(get("/api/municipal/hubs").header("Authorization", municipalToken))
        .andExpect(status().isOk());
  }

  private org.springframework.test.web.servlet.ResultActions book(
      String token, String kartId, long startMinute, long endMinute) throws Exception {
    var base = Instant.now().plusSeconds(600).truncatedTo(ChronoUnit.SECONDS);
    var start = base.plusSeconds(startMinute * 60);
    var end = base.plusSeconds(endMinute * 60);
    return mockMvc.perform(
        post("/api/bookings")
            .header("Authorization", token)
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"hubId":"central-square","kartId":"%s","startsAt":"%s","endsAt":"%s"}
                """
                    .formatted(kartId, start, end)));
  }

  private UUID createUser(UserRole role) {
    var id = UUID.randomUUID();
    users.save(
        new UserAccount(
            id,
            "karty-44-" + id,
            "karty-44-" + id + "@example.com",
            "not-used",
            role));
    return id;
  }

  private void configurePaymentMethod(UUID userId) {
    var session = payments.createSetupSession(userId);
    payments.completeSetup(userId, session.setupIntentId()).orElseThrow();
  }

  private String bearer(UUID userId) {
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("kartylicious-test")
            .subject(userId.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(300))
            .claim("role", users.findById(userId).orElseThrow().role().name())
            .build();
    return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
  }

  private List<String> concurrently(Callable<String> first, Callable<String> second)
      throws Exception {
    try (var executor = Executors.newFixedThreadPool(2)) {
      var ready = new CountDownLatch(2);
      var start = new CountDownLatch(1);
      var firstResult =
          executor.submit(
              () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return first.call();
              });
      var secondResult =
          executor.submit(
              () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return second.call();
              });
      assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      return List.of(
          firstResult.get(10, TimeUnit.SECONDS), secondResult.get(10, TimeUnit.SECONDS));
    }
  }
}
