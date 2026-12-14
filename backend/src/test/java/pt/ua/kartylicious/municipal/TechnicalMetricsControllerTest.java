package pt.ua.kartylicious.municipal;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@WebMvcTest(TechnicalMetricsController.class)
@Import({SecurityConfiguration.class, JwtConfiguration.class})
class TechnicalMetricsControllerTest {
  private static final UUID USER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000047");
  private static final String METRICS = "/api/municipal/technical-metrics";

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtEncoder jwtEncoder;
  @MockitoBean private TechnicalMetricsService metrics;
  @MockitoBean private UserAccountRepository users;

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void municipalWorkerReceivesTheTechnicalMetricsSnapshot() throws Exception {
    when(metrics.technicalMetrics())
        .thenReturn(
            new TechnicalMetricsResponse(
                234.5, 120.0, 145.0, 1.25, 2.5, false, null));

    mockMvc
        .perform(get(METRICS).header("Authorization", bearer(UserRole.MUNICIPAL_WORKER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bookingApiLatencyP95Millis").value(234.5))
        .andExpect(jsonPath("$.hubListApiLatencyP95Millis").value(120.0))
        .andExpect(jsonPath("$.hubDetailApiLatencyP95Millis").value(145.0))
        .andExpect(jsonPath("$.apiErrorRatePercent").value(1.25))
        .andExpect(jsonPath("$.telemetryProcessingLagSeconds").value(2.5))
        .andExpect(jsonPath("$.telemetryDelayed").value(false))
        .andExpect(jsonPath("$.telemetryFreshnessMessage").value(nullValue()));

    verify(metrics).technicalMetrics();
  }

  @ParameterizedTest
  @ValueSource(strings = {"END_USER", "OPERATOR", "ADMIN"})
  @Requirement({"KARTY-47", "BR12"})
  void deniesEveryNonMunicipalRole(String role) throws Exception {
    mockMvc
        .perform(
            get(METRICS)
                .header("Authorization", bearer(UserRole.valueOf(role))))
        .andExpect(status().isForbidden());

    verifyNoInteractions(metrics);
  }

  @Test
  @Requirement({"KARTY-47", "BR12"})
  void requiresAuthentication() throws Exception {
    mockMvc.perform(get(METRICS)).andExpect(status().isUnauthorized());
    verifyNoInteractions(metrics);
  }

  private String bearer(UserRole role) {
    when(users.findById(USER_ID))
        .thenReturn(
            Optional.of(
                new UserAccount(
                    USER_ID,
                    "karty-47-test-user",
                    "karty-47-test-user@example.test",
                    "not-used",
                    role)));
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("kartylicious-test")
            .subject(USER_ID.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(300))
            .claim("role", role.name())
            .build();
    return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
  }
}
