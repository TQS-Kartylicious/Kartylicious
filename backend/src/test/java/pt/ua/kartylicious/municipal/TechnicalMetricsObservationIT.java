package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pt.ua.kartylicious.observability.RollingApiMetrics;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TechnicalMetricsObservationIT {
  private static final String METRICS = "/api/municipal/technical-metrics";

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine");

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private UserAccountRepository users;
  @Autowired private RollingApiMetrics apiMetrics;

  @DynamicPropertySource
  static void registerDatabaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
  }

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void observesCompletedHubRequestsOnceAndExcludesTheMetricsEndpoint() throws Exception {
    var endUserAuthorization = bearer(UserRole.END_USER);
    var municipalWorkerAuthorization = bearer(UserRole.MUNICIPAL_WORKER);
    var before = apiMetrics.snapshot(Instant.now()).eligibleRequests();

    mockMvc
        .perform(get("/api/hubs").header("Authorization", endUserAuthorization))
        .andExpect(status().isOk());

    var afterHubList = apiMetrics.snapshot(Instant.now());
    assertThat(afterHubList.eligibleRequests()).isEqualTo(before + 1);

    mockMvc
        .perform(get(METRICS).header("Authorization", municipalWorkerAuthorization))
        .andExpect(status().isOk())
        .andExpect(result -> assertThat(result.getResponse().getContentAsString())
            .contains("\"hubListApiLatencyP95Millis\":"));

    assertThat(apiMetrics.snapshot(Instant.now()).eligibleRequests())
        .isEqualTo(afterHubList.eligibleRequests());
    assertThat(afterHubList.hubListP95Millis()).isNotNull();
  }

  private String bearer(UserRole role) {
    var id = UUID.randomUUID();
    users.save(
        new UserAccount(
            id,
            "karty-47-observation-" + id,
            "karty-47-observation-" + id + "@example.test",
            "not-used",
            role));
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
