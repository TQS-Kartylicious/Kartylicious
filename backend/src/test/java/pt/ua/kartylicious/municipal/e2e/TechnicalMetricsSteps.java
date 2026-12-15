package pt.ua.kartylicious.municipal.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import pt.ua.kartylicious.e2e.support.E2eSupport;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;
import tools.jackson.databind.json.JsonMapper;

public class TechnicalMetricsSteps {
  private static final String TEST_METRICS_KEY = "kartylicious.test.technicalMetrics";
  private static final String METRICS_ENDPOINT = "/api/municipal/technical-metrics";
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String MOCK_FETCH_SCRIPT =
      """
      const config = JSON.parse(sessionStorage.getItem('kartylicious.test.technicalMetrics') || '{}');
      if (config.enabled) {
        const metrics = {
          ...config,
          requests: 0,
          active: 0,
          maxActive: 0,
          authorizationHeaders: [],
        };
        window.__technicalMetricsMock = metrics;
        const originalFetch = window.fetch.bind(window);
        window.fetch = async (input, init = {}) => {
          const url = typeof input === 'string' ? input : input.url;
          if (!url.includes('/api/municipal/technical-metrics')) {
            return originalFetch(input, init);
          }
          metrics.requests += 1;
          metrics.active += 1;
          metrics.authorizationHeaders.push(
            new Headers(init.headers).get('Authorization'),
          );
          metrics.maxActive = Math.max(metrics.maxActive, metrics.active);
          try {
            await new Promise((resolve, reject) => {
              const signal = init.signal;
              const timeoutId = window.setTimeout(() => {
                signal?.removeEventListener('abort', abort);
                resolve();
              }, metrics.delayMs);
              const abort = () => {
                window.clearTimeout(timeoutId);
                reject(new DOMException('Aborted', 'AbortError'));
              };
              if (signal?.aborted) {
                abort();
              } else {
                signal?.addEventListener('abort', abort, { once: true });
              }
            });
            return new Response(JSON.stringify(metrics.body), {
              status: metrics.status,
              headers: { 'Content-Type': 'application/json' },
            });
          } finally {
            metrics.active -= 1;
          }
        };
      }
      """;
  private final AtomicInteger technicalMetricsRequests = new AtomicInteger();
  private int requestsBeforeTelemetry;
  private String previousMetricsToken;
  private String replacementMetricsToken;
  private int requestsAtReplacementPoll;
  private int headersBeforeReplacement;

  @Before(value = "@KARTY-47", order = 10001)
  public void resetMetricsBeforeScenario() throws Exception {
    var response =
        page()
            .request()
            .post(
                E2eSupport.backendUrl() + "/internal/e2e/technical-metrics/reset",
                RequestOptions.create().setHeader("Authorization", "Bearer " + adminToken()));
    assertThat(response.status()).isEqualTo(204);
  }

  @Given("I am observing requests to the technical metrics endpoint")
  public void observeTechnicalMetricsRequests() {
    page()
        .onRequest(
            request -> {
              if (request.url().contains(METRICS_ENDPOINT)) {
                technicalMetricsRequests.incrementAndGet();
              }
            });
  }

  @Given("the technical metrics endpoint delays its response for {int} milliseconds")
  public void delaysResponse(int delayMillis) {
    configureMetricsMock(snapshot(100.0, 80.0, 90.0, 0.0, 2.0, false, null), 200, delayMillis);
  }

  @When("I generate a hub-list latency observation as an End User")
  public void generateHubListLatencyObservation() throws Exception {
    var client = page().request();
    var suffix = UUID.randomUUID();
    var username = "metrics-" + suffix;
    var email = username + "@example.test";
    var password = "synthetic-latency-password";
    var registration =
        client.post(
            E2eSupport.baseUrl() + "/api/registration",
            RequestOptions.create()
                .setData(Map.of("username", username, "email", email, "password", password)));
    assertThat(registration.status()).isEqualTo(201);

    var login =
        client.post(
            E2eSupport.baseUrl() + "/api/auth/login",
            RequestOptions.create().setData(Map.of("user", email, "password", password)));
    assertThat(login.status()).isEqualTo(200);
    var token = JSON.readTree(login.text()).path("token").asText();

    var hubs =
        client.get(
            E2eSupport.baseUrl() + "/api/hubs",
            RequestOptions.create().setHeader("Authorization", "Bearer " + token));
    assertThat(hubs.status()).isEqualTo(200);
  }

  @Given("I record a successful hub-list request for latency")
  public void recordSuccessfulHubListRequest() throws Exception {
    var client = page().request();
    var suffix = UUID.randomUUID();
    var username = "karty-47-latency-" + suffix;
    var email = username + "@example.test";
    var password = "synthetic-latency-password";
    var registration =
        client.post(
            E2eSupport.baseUrl() + "/api/registration",
            RequestOptions.create()
                .setData(Map.of("username", username, "email", email, "password", password)));
    assertThat(registration.status()).isEqualTo(201);

    var login =
        client.post(
            E2eSupport.baseUrl() + "/api/auth/login",
            RequestOptions.create().setData(Map.of("user", email, "password", password)));
    assertThat(login.status()).isEqualTo(200);
    var token = JSON.readTree(login.text()).path("token").asText();
    var hubs =
        client.get(
            E2eSupport.baseUrl() + "/api/hubs",
            RequestOptions.create().setHeader("Authorization", "Bearer " + token));
    assertThat(hubs.status()).isEqualTo(200);
  }

  @When("telemetry becomes delayed while the dashboard is open")
  public void telemetryBecomesDelayed() throws Exception {
    requestsBeforeTelemetry = technicalMetricsRequests.get();
    var publisher =
        new MqttClient(
            E2eSupport.mqttUrl(),
            "karty-47-" + UUID.randomUUID(),
            new MemoryPersistence());
    publisher.connect();
    try {
      var recordedAt = Instant.now().minusSeconds(6).truncatedTo(ChronoUnit.MICROS);
      var payload =
          """
          {"batteryLevel":84,"hubId":null,"locked":true,"criticalFault":false,"recordedAt":"%s"}
          """
              .formatted(recordedAt);
      publisher.publish(
          "kartylicious/karts/K-101/telemetry",
          payload.getBytes(StandardCharsets.UTF_8),
          1,
          true);
    } finally {
      publisher.disconnect();
      publisher.close();
    }
  }

  @Then("the technical metrics show {string} as {string}")
  public void showsMetric(String label, String value) {
    assertThat(metric(label)).containsText(value);
  }

  @Then("the technical metrics show {string} as a measured value in milliseconds")
  public void showsMeasuredLatency(String label) {
    page()
        .waitForFunction(
            "(metricLabel) => Array.from(document.querySelectorAll('[role=\"group\"]')).some("
                + "(card) => card.getAttribute('aria-label') === metricLabel "
                + "&& /\\b\\d+(?:\\.\\d+)? ms\\b/.test(card.textContent || ''))",
            label,
            new Page.WaitForFunctionOptions().setTimeout(8000));
    assertThat(metric(label).innerText()).containsPattern("\\b\\d+(?:\\.\\d+)? ms\\b");
  }

  @Then("the technical metrics dashboard shows {string}")
  public void showsExactFreshnessMessage(String message) {
    assertThat(page().getByText(message, new Page.GetByTextOptions().setExact(true))).isVisible();
  }

  @Then("the mounted technical metrics dashboard updates to show delayed status without reload")
  public void mountedDashboardUpdatesWithoutReload() {
    page().waitForTimeout(6000);
    assertThat(technicalMetricsRequests.get()).isGreaterThan(requestsBeforeTelemetry);
    assertThat(page().getByText("Delayed", new Page.GetByTextOptions().setExact(true))).isVisible();
    assertThat(page()).hasURL(E2eSupport.baseUrl() + "/dashboard");
  }

  @Then("the slow technical metrics poll does not overlap")
  public void slowPollDoesNotOverlap() {
    page().waitForTimeout(5500);
    var counts =
        page()
            .evaluate(
                "() => ({ requests: window.__technicalMetricsMock.requests, "
                    + "active: window.__technicalMetricsMock.active, "
                    + "maxActive: window.__technicalMetricsMock.maxActive })");
    assertThat(counts).isInstanceOf(Map.class);
    @SuppressWarnings("unchecked")
    var requestCounts = (Map<String, Number>) counts;
    assertThat(requestCounts.get("requests").intValue()).isEqualTo(1);
    assertThat(requestCounts.get("active").intValue()).isEqualTo(1);
    assertThat(requestCounts.get("maxActive").intValue()).isEqualTo(1);
  }

  @When("the next technical metrics refresh fails")
  public void nextRefreshFails() throws Exception {
    page().waitForFunction(
        "() => window.__technicalMetricsMock.active === 0",
        null,
        new Page.WaitForFunctionOptions().setTimeout(8000));
    page().evaluate(
        "() => { window.__technicalMetricsMock.status = 503; "
            + "window.__technicalMetricsMock.delayMs = 0; "
            + "window.__technicalMetricsMock.body = { message: 'Simulated metrics failure.' }; }");
    page()
        .waitForFunction(
            "() => window.__technicalMetricsMock.requests >= 2 "
                + "&& document.body.innerText.includes('Simulated metrics failure.')",
            null,
            new Page.WaitForFunctionOptions().setTimeout(6000));
  }

  @Then("the last successful technical metrics snapshot remains visible")
  public void lastSnapshotRemainsVisible() {
    assertThat(metric("Booking API latency (p95)")).containsText("100 ms");
    assertThat(page().getByText("Simulated metrics failure.", new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @When("the technical metrics refresh succeeds again")
  public void refreshSucceedsAgain() throws Exception {
    page().evaluate(
        "(body) => { window.__technicalMetricsMock.status = 200; "
            + "window.__technicalMetricsMock.body = body; }",
        snapshot(200.0, 90.0, 100.0, 0.0, 1.0, false, null));
    page()
        .waitForFunction(
            "() => window.__technicalMetricsMock.requests >= 3 "
                + "&& document.body.innerText.includes('200 ms')",
            null,
            new Page.WaitForFunctionOptions().setTimeout(6000));
  }

  @Then("the background error is cleared and the new snapshot is visible")
  public void backgroundErrorIsCleared() {
    assertThat(page().getByRole(AriaRole.ALERT)).hasCount(0);
    assertThat(metric("Booking API latency (p95)")).containsText("200 ms");
  }

  @When("I log out of the technical metrics dashboard")
  public void logOut() {
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Logout")).click();
    page().waitForURL("**/login");
  }

  @When("I log out while the technical metrics request is active")
  public void logOutWithActiveRequest() {
    page()
        .waitForFunction(
            "() => window.__technicalMetricsMock.active === 1",
            null,
            new Page.WaitForFunctionOptions().setTimeout(3000));
    logOut();
  }

  @Then("technical metrics polling stops after unmount")
  public void pollingStopsAfterUnmount() {
    var before = requestCount();
    page().waitForTimeout(5500);
    assertThat(requestCount()).isEqualTo(before);
  }

  @Then("the active technical metrics request is cancelled and polling stops")
  public void activeRequestIsCancelledAndPollingStops() {
    page()
        .waitForFunction(
            "() => window.__technicalMetricsMock.active === 0",
            null,
            new Page.WaitForFunctionOptions().setTimeout(2000));
    var before = requestCount();
    page().waitForTimeout(5500);
    assertThat(requestCount()).isEqualTo(before);
  }

  @When("I sign in as a different municipal worker")
  public void signInAsDifferentMunicipalWorker() throws Exception {
    page()
        .waitForFunction(
            "() => window.__technicalMetricsMock.active === 1",
            null,
            new Page.WaitForFunctionOptions().setTimeout(3000));
    previousMetricsToken =
        (String) page().evaluate("() => sessionStorage.getItem('kartylicious.auth.token')");

    var adminToken = adminToken();
    var suffix = UUID.randomUUID();
    var username = "municipal-poll-" + suffix;
    var email = username + "@example.test";
    var password = "synthetic-municipal-password";
    var creation =
        page()
            .request()
            .post(
                E2eSupport.baseUrl() + "/api/admin/users",
                RequestOptions.create()
                    .setHeader("Authorization", "Bearer " + adminToken)
                    .setData(
                        Map.of(
                            "username", username,
                            "email", email,
                            "password", password,
                            "role", "MUNICIPAL_WORKER")));
    assertThat(creation.status()).isEqualTo(201);

    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Logout")).click();
    page().waitForURL("**/login");
    page()
        .waitForFunction(
            "() => window.__technicalMetricsMock.active === 0",
            null,
            new Page.WaitForFunctionOptions().setTimeout(2000));
    headersBeforeReplacement =
        ((Number)
                page()
                    .evaluate(
                        "() => window.__technicalMetricsMock.authorizationHeaders.length"))
            .intValue();

    page().getByLabel("Email").fill(email);
    page().getByLabel("Password").fill(password);
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log in")).click();
    page().waitForURL("**/dashboard");
    replacementMetricsToken =
        (String) page().evaluate("() => sessionStorage.getItem('kartylicious.auth.token')");
    assertThat(replacementMetricsToken).isNotEqualTo(previousMetricsToken);
    page()
        .waitForFunction(
            "(token) => window.__technicalMetricsMock.active === 1 "
                + "&& window.__technicalMetricsMock.authorizationHeaders.includes('Bearer ' + token)",
            replacementMetricsToken,
            new Page.WaitForFunctionOptions().setTimeout(3000));
    requestsAtReplacementPoll = requestCount();
  }

  @Then("technical metrics polling uses the replacement token without overlap")
  public void pollingUsesReplacementTokenWithoutOverlap() {
    page().waitForTimeout(5500);
    var metrics =
        page()
            .evaluate(
                "() => ({ requests: window.__technicalMetricsMock.requests, "
                    + "active: window.__technicalMetricsMock.active, "
                    + "maxActive: window.__technicalMetricsMock.maxActive, "
                    + "authorizationHeaders: window.__technicalMetricsMock.authorizationHeaders })");
    assertThat(metrics).isInstanceOf(Map.class);
    @SuppressWarnings("unchecked")
    var state = (Map<String, Object>) metrics;
    assertThat(((Number) state.get("requests")).intValue()).isEqualTo(requestsAtReplacementPoll);
    assertThat(((Number) state.get("active")).intValue()).isEqualTo(1);
    assertThat(((Number) state.get("maxActive")).intValue()).isEqualTo(1);
    @SuppressWarnings("unchecked")
    var headers = (List<String>) state.get("authorizationHeaders");
    assertThat(headers.subList(headersBeforeReplacement, headers.size()))
        .containsOnly("Bearer " + replacementMetricsToken);
  }

  @Then("the technical metrics dashboard is not available")
  public void dashboardIsNotAvailable() {
    assertThat(
            page()
                .getByRole(
                    AriaRole.HEADING, new Page.GetByRoleOptions().setName("Technical Metrics")))
        .hasCount(0);
  }

  @Then("the technical metrics endpoint denies the end user with status {int}")
  public void endpointDeniesEndUser(int expectedStatus) {
    var token =
        (String)
            page()
                .evaluate(
                    "() => sessionStorage.getItem('kartylicious.auth.token')");
    var response =
        page()
            .request()
            .get(
                E2eSupport.baseUrl() + METRICS_ENDPOINT,
                RequestOptions.create().setHeader("Authorization", "Bearer " + token));
    assertThat(response.status()).isEqualTo(expectedStatus);
  }

  private void configureMetricsMock(Map<String, Object> body, int status, int delayMillis) {
    page().navigate(E2eSupport.baseUrl() + "/login");
    page().evaluate("() => sessionStorage.removeItem('" + TEST_METRICS_KEY + "')");
    page()
        .evaluate(
            "(config) => sessionStorage.setItem('"
                + TEST_METRICS_KEY
                + "', JSON.stringify(config))",
            Map.of(
                "enabled", true,
                "body", body,
                "status", status,
                "delayMs", delayMillis));
    page().addInitScript(MOCK_FETCH_SCRIPT);
  }

  private Map<String, Object> snapshot(
      Double bookingLatency,
      Double hubListLatency,
      Double hubDetailLatency,
      Double errorRate,
      Double processingLag,
      boolean delayed,
      String freshnessMessage) {
    var body = new LinkedHashMap<String, Object>();
    body.put("bookingApiLatencyP95Millis", bookingLatency);
    body.put("hubListApiLatencyP95Millis", hubListLatency);
    body.put("hubDetailApiLatencyP95Millis", hubDetailLatency);
    body.put("apiErrorRatePercent", errorRate);
    body.put("telemetryProcessingLagSeconds", processingLag);
    body.put("telemetryDelayed", delayed);
    body.put("telemetryFreshnessMessage", freshnessMessage);
    return body;
  }

  private Locator metric(String label) {
    return page().getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName(label));
  }

  private int requestCount() {
    return ((Number)
            page()
                .evaluate("() => window.__technicalMetricsMock.requests"))
        .intValue();
  }

  private String adminToken() throws Exception {
    var adminEmail =
        E2eSupport.environmentOr("e2e.admin.email", "E2E_ADMIN_EMAIL", "admin@kartylicious.test");
    var adminPassword =
        E2eSupport.environmentOr(
            "e2e.admin.password", "E2E_ADMIN_PASSWORD", "change-me-admin-pass");
    var login =
        page()
            .request()
            .post(
                E2eSupport.baseUrl() + "/api/auth/login",
                RequestOptions.create().setData(Map.of("user", adminEmail, "password", adminPassword)));
    assertThat(login.status()).isEqualTo(200);
    var token = JSON.readTree(login.text()).path("token").asText();
    assertThat(token).isNotBlank();
    return token;
  }

  private Page page() {
    return PlaywrightContext.page();
  }
}
