package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pt.ua.kartylicious.bookings.Booking;
import pt.ua.kartylicious.bookings.BookingStatus;
import pt.ua.kartylicious.bookings.port.BookingRepository;
import pt.ua.kartylicious.hubs.HubDirectoryService;
import pt.ua.kartylicious.hubs.TelemetrySnapshot;
import pt.ua.kartylicious.hubs.port.TelemetryPort;
import pt.ua.kartylicious.observability.RollingApiMetrics;
import pt.ua.kartylicious.observability.TelemetryMetricsState;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import pt.ua.kartylicious.rides.Ride;
import pt.ua.kartylicious.rides.RideStatus;
import pt.ua.kartylicious.rides.port.RideRepository;
import pt.ua.kartylicious.support.SyntheticPaymentFixtures;

@SpringBootTest(
    properties = {
      "management.endpoints.web.exposure.include=health,prometheus",
      "management.prometheus.metrics.export.enabled=true",
      "monitoring.scrape.enabled=true",
      "monitoring.scrape.username=prometheus-test",
      "monitoring.scrape.password=synthetic-test-password"
    })
@ActiveProfiles("e2e")
@AutoConfigureMockMvc
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class TechnicalMetricsObservationIT {
  private static final String METRICS = "/api/municipal/technical-metrics";
  private static final String METRICS_RESET = "/internal/e2e/technical-metrics/reset";
  private static final String HUB_ID = "central-square";

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine");

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private UserAccountRepository users;
  @Autowired private BookingRepository bookings;
  @Autowired private RideRepository rides;
  @Autowired private RollingApiMetrics apiMetrics;
  @Autowired private TelemetryMetricsState telemetryMetrics;
  @MockitoBean private HubDirectoryService hubDirectory;
  @MockitoBean private TelemetryPort telemetry;

  @DynamicPropertySource
  static void registerDatabaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
  }

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void exposesPrometheusMetricsOnlyWithScrapeCredentials() throws Exception {
    mockMvc
        .perform(get("/actuator/health"))
        .andExpect(status().isOk());

    mockMvc
        .perform(get("/actuator/prometheus"))
        .andExpect(status().isUnauthorized());

    var credentials =
        Base64.getEncoder()
            .encodeToString(
                "prometheus-test:synthetic-test-password".getBytes(StandardCharsets.UTF_8));
    mockMvc
        .perform(get("/actuator/prometheus").header("Authorization", "Basic " + credentials))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(containsString("kartylicious_telemetry_processing_lag_seconds")));

    mockMvc
        .perform(post("/actuator/prometheus").header("Authorization", "Basic " + credentials))
        .andExpect(status().isForbidden());
  }

  @Test
  @Requirement({"KARTY-47", "BR12", "BR14"})
  void observesRouteGroupsAndIncludesOnlyUnmarkedBusinessRejectionsInErrorRate()
      throws Exception {
    var riderId = createUser(UserRole.END_USER);
    var reservationOwnerId = createUser(UserRole.END_USER);
    var hubFullRiderId = createUser(UserRole.END_USER);
    var municipalWorkerId = createUser(UserRole.MUNICIPAL_WORKER);
    var riderAuthorization = bearer(riderId);
    var hubFullRiderAuthorization = bearer(hubFullRiderId);
    var municipalAuthorization = bearer(municipalWorkerId);

    jdbc.update(
        "update karts set hub_id = ?, status = 'AVAILABLE', active = true, "
            + "critical_fault = false, battery_level = 84, locked = true "
            + "where id in ('K-101', 'K-102', 'K-103', 'K-104', 'K-105', 'K-106')",
        HUB_ID);
    jdbc.update(
        "update karts set status = 'LOW_BATTERY', battery_level = 19 where id = 'K-102'");
    jdbc.update(
        "update karts set status = 'IN_MAINTENANCE', critical_fault = true "
            + "where id = 'K-103'");
    jdbc.update(
        "update karts set status = 'IN_USE', locked = false where id in ('K-104', 'K-106')");

    var bookingStartsAt = Instant.now().plusSeconds(600).truncatedTo(ChronoUnit.MICROS);
    var bookingEndsAt = bookingStartsAt.plusSeconds(900);
    bookings.save(
        new Booking(
            UUID.randomUUID(),
            reservationOwnerId,
            HUB_ID,
            "K-101",
            bookingStartsAt,
            bookingEndsAt,
            BookingStatus.ACTIVE));

    var activeRideId = UUID.randomUUID();
    rides.save(
        new Ride(
            activeRideId,
            riderId,
            HUB_ID,
            "K-104",
            Instant.now().minusSeconds(30),
            RideStatus.ACTIVE));
    var hubFullRideId = UUID.randomUUID();
    rides.save(
        new Ride(
            hubFullRideId,
            hubFullRiderId,
            HUB_ID,
            "K-106",
            Instant.now().minusSeconds(30),
            RideStatus.ACTIVE));
    jdbc.update(
        "update hubs set capacity = (select count(*) from karts "
            + "where hub_id = ? and status not in ('IN_USE', 'RETIRED')) where id = ?",
        HUB_ID,
        HUB_ID);
    when(telemetry.latestFor("K-106"))
        .thenReturn(
            java.util.Optional.of(
                new TelemetrySnapshot(
                    "K-106", HUB_ID, 84, false, Instant.now().minusSeconds(1))));
    when(hubDirectory.getHub(HUB_ID))
        .thenReturn(new HubDirectoryService.HubDetails(HUB_ID, "Central Square", "Main Street", List.of()));

    var initial = apiMetrics.snapshot(Instant.now());
    assertThat(initial.eligibleRequests()).isZero();
    assertThat(initial.serverErrors()).isZero();
    assertThat(initial.bookingP95Millis()).isNull();
    assertThat(initial.hubDetailP95Millis()).isNull();

    mockMvc
        .perform(
            postBooking(
                riderAuthorization,
                "K-101",
                bookingStartsAt.plusSeconds(60),
                bookingEndsAt.plusSeconds(60)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("The kart is no longer available."));
    var afterExpectedBookingContention = apiMetrics.snapshot(Instant.now());
    assertThat(afterExpectedBookingContention.eligibleRequests()).isZero();
    assertThat(afterExpectedBookingContention.bookingP95Millis()).isNotNull();

    mockMvc
        .perform(
            patch("/api/rides/{rideId}", hubFullRideId)
                .header("Authorization", hubFullRiderAuthorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"hubId\":\"" + HUB_ID + "\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("The hub is full"));
    assertThat(apiMetrics.snapshot(Instant.now()).eligibleRequests()).isZero();

    mockMvc
        .perform(postBooking(riderAuthorization, "K-102", bookingStartsAt, bookingEndsAt))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("The kart is no longer available."));
    mockMvc
        .perform(postBooking(riderAuthorization, "K-103", bookingStartsAt, bookingEndsAt))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("The kart is no longer available."));
    mockMvc
        .perform(postBooking(riderAuthorization, "K-999", bookingStartsAt, bookingEndsAt))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("The kart is no longer available."));
    mockMvc
        .perform(
            post("/api/rides")
                .header("Authorization", riderAuthorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"hubId\":\"" + HUB_ID + "\",\"kartId\":\"K-105\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("Only one active trip is allowed per user."));

    mockMvc.perform(get("/api/hubs/{hubId}", HUB_ID)).andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            get("/api/hubs/{hubId}", HUB_ID).header("Authorization", municipalAuthorization))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/hubs/{hubId}", HUB_ID).header("Authorization", riderAuthorization))
        .andExpect(status().isOk());

    doThrow(
            new ResponseStatusException(
                org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR, "Synthetic failure"))
        .when(hubDirectory)
        .listHubs();
    mockMvc
        .perform(get("/api/hubs").header("Authorization", riderAuthorization))
        .andExpect(status().isInternalServerError());

    var observed = apiMetrics.snapshot(Instant.now());
    assertThat(observed.eligibleRequests()).isEqualTo(8);
    assertThat(observed.serverErrors()).isEqualTo(1);
    assertThat(observed.errorRatePercent()).isEqualTo(12.5);
    assertThat(observed.bookingP95Millis()).isNotNull();
    assertThat(observed.hubDetailP95Millis()).isNotNull();

    mockMvc
        .perform(get(METRICS).header("Authorization", municipalAuthorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.apiErrorRatePercent").value(12.5))
        .andExpect(jsonPath("$.bookingApiLatencyP95Millis").isNumber())
        .andExpect(jsonPath("$.hubDetailApiLatencyP95Millis").isNumber());
    var afterMetricsEndpoint = apiMetrics.snapshot(Instant.now());
    assertThat(afterMetricsEndpoint.eligibleRequests()).isEqualTo(observed.eligibleRequests());
    assertThat(afterMetricsEndpoint.serverErrors()).isEqualTo(observed.serverErrors());
  }

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void e2eMetricsResetRequiresAdminAndClearsInMemoryObservations() throws Exception {
    var endUserId = createUser(UserRole.END_USER);
    var municipalWorkerId = createUser(UserRole.MUNICIPAL_WORKER);
    var adminId = createUser(UserRole.ADMIN);
    when(hubDirectory.getHub(HUB_ID))
        .thenReturn(
            new HubDirectoryService.HubDetails(HUB_ID, "Central Square", "Main Street", List.of()));

    mockMvc
        .perform(
            get("/api/hubs/{hubId}", HUB_ID).header("Authorization", bearer(endUserId)))
        .andExpect(status().isOk());
    telemetryMetrics.recordAppliedReceipt(Instant.now());
    telemetryMetrics.recordProcessingLag(Duration.ofMillis(400));
    var beforeDeniedReset = apiMetrics.snapshot(Instant.now());
    assertThat(beforeDeniedReset.hubDetailP95Millis()).isNotNull();
    var telemetryBeforeDeniedReset =
        telemetryMetrics.snapshot(Instant.now(), Duration.ofSeconds(5), Duration.ofSeconds(5));
    assertThat(telemetryBeforeDeniedReset.lastAppliedReceiptAt()).isNotNull();
    assertThat(telemetryBeforeDeniedReset.lastProcessingLag()).isEqualTo(Duration.ofMillis(400));

    mockMvc.perform(post(METRICS_RESET)).andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            post(METRICS_RESET).header("Authorization", bearer(municipalWorkerId)))
        .andExpect(status().isForbidden());
    var afterDeniedReset = apiMetrics.snapshot(Instant.now());
    assertThat(afterDeniedReset.hubDetailP95Millis())
        .isEqualTo(beforeDeniedReset.hubDetailP95Millis());
    assertThat(afterDeniedReset.eligibleRequests())
        .isEqualTo(beforeDeniedReset.eligibleRequests());
    var telemetryAfterDeniedReset =
        telemetryMetrics.snapshot(Instant.now(), Duration.ofSeconds(5), Duration.ofSeconds(5));
    assertThat(telemetryAfterDeniedReset.lastAppliedReceiptAt())
        .isEqualTo(telemetryBeforeDeniedReset.lastAppliedReceiptAt());
    assertThat(telemetryAfterDeniedReset.lastProcessingLag())
        .isEqualTo(telemetryBeforeDeniedReset.lastProcessingLag());

    mockMvc
        .perform(post(METRICS_RESET).header("Authorization", bearer(adminId)))
        .andExpect(status().isNoContent());
    var afterAdminReset = apiMetrics.snapshot(Instant.now());
    assertThat(afterAdminReset.bookingP95Millis()).isNull();
    assertThat(afterAdminReset.hubListP95Millis()).isNull();
    assertThat(afterAdminReset.hubDetailP95Millis()).isNull();
    assertThat(afterAdminReset.eligibleRequests()).isZero();
    assertThat(afterAdminReset.serverErrors()).isZero();
    var telemetryAfterAdminReset =
        telemetryMetrics.snapshot(Instant.now(), Duration.ofSeconds(5), Duration.ofSeconds(5));
    assertThat(telemetryAfterAdminReset.lastAppliedReceiptAt()).isNull();
    assertThat(telemetryAfterAdminReset.lastProcessingLag()).isNull();
    assertThat(telemetryAfterAdminReset.freshnessMessage())
        .isEqualTo("No recent telemetry received.");
  }

  private UUID createUser(UserRole role) {
    var id = UUID.randomUUID();
    users.save(
        new UserAccount(
            id,
            "karty-47-observation-" + id,
            "karty-47-observation-" + id + "@example.test",
            "not-used",
            role));
    if (role == UserRole.END_USER) {
      SyntheticPaymentFixtures.saveApproved(jdbc, id);
    }
    return id;
  }

  private String bearer(UUID userId) {
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("kartylicious-test")
            .subject(userId.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(300))
            .build();
    return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
  }

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder postBooking(
      String authorization, String kartId, Instant startsAt, Instant endsAt) {
    return post("/api/bookings")
        .header("Authorization", authorization)
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            """
            {"hubId":"%s","kartId":"%s","startsAt":"%s","endsAt":"%s"}
            """
                .formatted(HUB_ID, kartId, startsAt, endsAt));
  }
}
