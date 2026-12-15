package pt.ua.kartylicious.municipal;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.LocalDate;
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

@WebMvcTest(MunicipalBusinessKpiController.class)
@Import({SecurityConfiguration.class, JwtConfiguration.class, MunicipalExceptionHandler.class})
class MunicipalBusinessKpiControllerTest {

  private static final UUID USER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000045");
  private static final String KPIS = "/api/municipal/business-kpis";

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtEncoder jwtEncoder;

  @MockitoBean private MunicipalBusinessKpiService kpis;
  @MockitoBean private UserAccountRepository users;

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR15"})
  void municipalWorkerReadsBusinessKpisForAPeriod() throws Exception {
    when(kpis.businessKpis(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-03")))
        .thenReturn(
            new BusinessKpis(
                LocalDate.parse("2026-11-01"),
                LocalDate.parse("2026-11-03"),
                true,
                null,
                25.5,
                1.5,
                4.5,
                90.0,
                95,
                false,
                10,
                9));

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-01")
                .param("endDate", "2026-11-03")
                .header("Authorization", bearer("MUNICIPAL_WORKER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.startDate").value("2026-11-01"))
        .andExpect(jsonPath("$.endDate").value("2026-11-03"))
        .andExpect(jsonPath("$.hasData").value(true))
        .andExpect(jsonPath("$.utilizationPercent").value(25.5))
        .andExpect(jsonPath("$.usesPerDay").value(1.5))
        .andExpect(jsonPath("$.averageRepairTimeHours").value(4.5))
        .andExpect(jsonPath("$.availabilityPercent").value(90.0))
        .andExpect(jsonPath("$.slaTargetPercent").value(95))
        .andExpect(jsonPath("$.slaMet").value(false))
        .andExpect(jsonPath("$.fleetSize").value(10))
        .andExpect(jsonPath("$.availableKarts").value(9));

    verify(kpis).businessKpis(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-03"));
  }

  @Test
  @Requirement({"KARTY-45", "BR12"})
  void rejectsAPeriodThatEndsBeforeItStartsWithTheRequiredMessage() throws Exception {
    when(kpis.businessKpis(LocalDate.parse("2026-11-03"), LocalDate.parse("2026-11-01")))
        .thenThrow(
            new MunicipalRulesExceptions.Invalid(
                "The end date must be after the start date."));

    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-03")
                .param("endDate", "2026-11-01")
                .header("Authorization", bearer("MUNICIPAL_WORKER")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("The end date must be after the start date."));
  }

  @ParameterizedTest
  @ValueSource(strings = {"not-a-date", "2026-13-01", "01-11-2026"})
  @Requirement({"KARTY-45", "BR12"})
  void rejectsMalformedDates(String startDate) throws Exception {
    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", startDate)
                .param("endDate", "2026-11-03")
                .header("Authorization", bearer("MUNICIPAL_WORKER")))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.message")
                .value("The start and end dates must use the YYYY-MM-DD format."));

    verifyNoInteractions(kpis);
  }

  @Test
  @Requirement({"KARTY-45", "BR12"})
  void requiresBothDates() throws Exception {
    mockMvc
        .perform(get(KPIS).header("Authorization", bearer("MUNICIPAL_WORKER")))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.message").value("The start date and end date are required."));

    verifyNoInteractions(kpis);
  }

  @ParameterizedTest
  @ValueSource(strings = {"END_USER", "OPERATOR", "ADMIN"})
  @Requirement({"KARTY-45", "KARTY-46", "BR12"})
  void deniesBusinessKpisToEveryOtherRole(String role) throws Exception {
    mockMvc
        .perform(
            get(KPIS)
                .param("startDate", "2026-11-01")
                .param("endDate", "2026-11-03")
                .header("Authorization", bearer(role)))
        .andExpect(status().isForbidden());

    verifyNoInteractions(kpis);
  }

  @Test
  @Requirement({"KARTY-45", "KARTY-46", "BR12"})
  void requiresAuthenticationForBusinessKpis() throws Exception {
    mockMvc
        .perform(get(KPIS).param("startDate", "2026-11-01").param("endDate", "2026-11-03"))
        .andExpect(status().isUnauthorized());

    verifyNoInteractions(kpis);
  }

  private String bearer(String role) {
    when(users.findById(USER_ID))
        .thenReturn(
            Optional.of(
                new UserAccount(
                    USER_ID,
                    "karty-45-test-user",
                    "karty-45-test-user@example.com",
                    "not-used",
                    UserRole.valueOf(role))));
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("kartylicious-test")
            .subject(USER_ID.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(300))
            .claim("role", role)
            .build();
    return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
  }
}
