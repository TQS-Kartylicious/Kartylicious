package pt.ua.kartylicious.municipal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.List;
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
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.municipal.port.MunicipalRulesRepository;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@WebMvcTest({MunicipalRulesController.class, MunicipalHubController.class})
@Import({
  SecurityConfiguration.class,
  JwtConfiguration.class,
  MunicipalRulesService.class,
  MunicipalHubService.class,
  MunicipalExceptionHandler.class
})
class MunicipalControllerTest {

  private static final UUID USER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000044");
  private static final String RULES = "/api/municipal/rules";
  private static final String HUBS = "/api/municipal/hubs";

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtEncoder jwtEncoder;

  @MockitoBean private MunicipalRulesRepository rules;
  @MockitoBean private HubRepository hubs;
  @MockitoBean private UserAccountRepository users;

  @Test
  @Requirement({"KARTY-44", "BR3"})
  void municipalWorkerReadsAndUpdatesTheMaximumReservationDuration() throws Exception {
    when(rules.findMaximumReservationDurationMinutes()).thenReturn(Optional.of(60L));
    when(rules.lockMaximumReservationDurationMinutes()).thenReturn(Optional.of(60L));
    var authorization = bearer("MUNICIPAL_WORKER");

    mockMvc
        .perform(get(RULES).header("Authorization", authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.maximumReservationDurationMinutes").value(60));

    mockMvc
        .perform(
            put(RULES)
                .header("Authorization", authorization)
                .contentType("application/json")
                .content("{\"maximumReservationDurationMinutes\":45}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.maximumReservationDurationMinutes").value(45))
        .andExpect(jsonPath("$.message").value("Rule updated."));

    verify(rules).updateMaximumReservationDurationMinutes(45L);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "1.5", "\"60\"", "null"})
  @Requirement({"KARTY-44", "BR3"})
  void rejectsInvalidMaximumReservationDurationsWithTheRequiredMessage(String minutes)
      throws Exception {
    mockMvc
        .perform(
            put(RULES)
                .header("Authorization", bearer("MUNICIPAL_WORKER"))
                .contentType("application/json")
                .content("{\"maximumReservationDurationMinutes\":" + minutes + "}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("The value must be a positive number."));

    verify(rules, never()).updateMaximumReservationDurationMinutes(anyLong());
  }

  @Test
  @Requirement({"KARTY-44", "BR6"})
  void municipalWorkerReadsHubOccupancyAndUpdatesCapacityAtTheBoundary() throws Exception {
    var hub = hub(5, 2);
    when(hubs.findAll()).thenReturn(List.of(hub));
    when(hubs.lockHub(hub.id())).thenReturn(Optional.of(hub));
    var authorization = bearer("MUNICIPAL_WORKER");

    mockMvc
        .perform(get(HUBS).header("Authorization", authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("hub"))
        .andExpect(jsonPath("$[0].capacity").value(5))
        .andExpect(jsonPath("$[0].occupancy").value(2));

    mockMvc
        .perform(
            put(HUBS + "/hub/capacity")
                .header("Authorization", authorization)
                .contentType("application/json")
                .content("{\"capacity\":2}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.capacity").value(2))
        .andExpect(jsonPath("$.occupancy").value(2))
        .andExpect(jsonPath("$.message").value("Capacity updated."));

    verify(hubs).updateHub(any(Hub.class));
  }

  @Test
  @Requirement({"KARTY-44", "BR6"})
  void rejectsACapacityBelowOccupancyWithTheRequiredMessage() throws Exception {
    var hub = hub(5, 3);
    when(hubs.lockHub(hub.id())).thenReturn(Optional.of(hub));

    mockMvc
        .perform(
            put(HUBS + "/hub/capacity")
                .header("Authorization", bearer("MUNICIPAL_WORKER"))
                .contentType("application/json")
                .content("{\"capacity\":2}"))
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.message")
                .value("Capacity cannot be lower than the number of karts currently parked."));

    verify(hubs, never()).updateHub(any(Hub.class));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "1.5", "\"2\"", "null"})
  @Requirement({"KARTY-44", "BR6"})
  void rejectsInvalidCapacitiesWithTheRequiredMessage(String capacity) throws Exception {
    mockMvc
        .perform(
            put(HUBS + "/hub/capacity")
                .header("Authorization", bearer("MUNICIPAL_WORKER"))
                .contentType("application/json")
                .content("{\"capacity\":" + capacity + "}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("The value must be a positive number."));

    verifyNoInteractions(hubs);
  }

  @ParameterizedTest
  @ValueSource(strings = {"END_USER", "OPERATOR", "ADMIN"})
  @Requirement({"KARTY-44", "BR12"})
  void deniesMunicipalOperationsToEveryOtherRole(String role) throws Exception {
    var authorization = bearer(role);

    mockMvc
        .perform(get(RULES).header("Authorization", authorization))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(RULES)
                .header("Authorization", authorization)
                .contentType("application/json")
                .content("{\"maximumReservationDurationMinutes\":45}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get(HUBS).header("Authorization", authorization))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(HUBS + "/hub/capacity")
                .header("Authorization", authorization)
                .contentType("application/json")
                .content("{\"capacity\":2}"))
        .andExpect(status().isForbidden());

    verifyNoInteractions(rules, hubs);
  }

  @Test
  @Requirement({"KARTY-44", "BR12"})
  void requiresAuthenticationForMunicipalOperations() throws Exception {
    mockMvc.perform(get(RULES)).andExpect(status().isUnauthorized());
    mockMvc.perform(get(HUBS)).andExpect(status().isUnauthorized());

    verifyNoInteractions(rules, hubs);
  }

  private Hub hub(int capacity, int occupiedKarts) {
    var karts =
        java.util.stream.IntStream.range(0, occupiedKarts)
            .mapToObj(
                index ->
                    new Kart(
                        "K-" + index,
                        "Mini-kart " + index,
                        80,
                        KartStatus.AVAILABLE,
                        true,
                        false))
            .toList();
    return new Hub("hub", "Central Hub", "Main Street", capacity, karts);
  }

  private String bearer(String role) {
    when(users.findById(USER_ID))
        .thenReturn(
            Optional.of(
                new UserAccount(
                    USER_ID,
                    "karty-44-test-user",
                    "karty-44-test-user@example.com",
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
