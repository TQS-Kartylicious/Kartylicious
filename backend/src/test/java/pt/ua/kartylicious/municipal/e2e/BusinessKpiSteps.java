package pt.ua.kartylicious.municipal.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import pt.ua.kartylicious.e2e.support.E2eSupport;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class BusinessKpiSteps {
  private static final String KPIS = "**/api/municipal/business-kpis*";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final String suffix = UUID.randomUUID().toString();
  private String selectedStartDate;
  private String selectedEndDate;

  @Given("the municipal KPI service reports business data for the selected period")
  public void reportsBusinessData() {
    stubKpis(200, kpiResponse(25.5, 1.5, 4.5, 90.0, 95, false, 10, 9));
  }

  @Given("the municipal KPI service reports availability equal to the SLA target")
  public void reportsAvailabilityAtTheTarget() {
    stubKpis(200, kpiResponse(50.0, 2.0, 1.0, 95.0, 95, true, 20, 19));
  }

  @Given("the municipal KPI service reports availability above the SLA target")
  public void reportsAvailabilityAboveTheTarget() {
    stubKpis(200, kpiResponse(50.0, 2.0, 1.0, 100.0, 95, true, 20, 20));
  }

  @Given("the municipal KPI service reports unavailable fleet availability")
  public void reportsUnavailableFleetAvailability() {
    stubKpis(200, kpiResponse(25.0, 1.0, null, null, 95, false, 0, 0));
  }

  @Given("the municipal KPI service rejects an invalid period")
  public void rejectsInvalidPeriod() {
    stubKpis(400, Map.of("message", "The end date must be after the start date."));
  }

  @Given("the municipal KPI service reports no data for the selected period")
  public void reportsNoData() {
    var body = kpiResponse(null, null, null, 90.0, 95, false, 10, 9);
    body.put("hasData", false);
    body.put("message", "No data available for this period.");
    stubKpis(200, body);
  }

  @When("I select the KPI period from {string} to {string}")
  public void selectsPeriod(String startDate, String endDate) {
    selectedStartDate = startDate;
    selectedEndDate = endDate;
    page().getByLabel("Start date").fill(startDate);
    page().getByLabel("End date").fill(endDate);
  }

  @When("I apply the KPI filter")
  public void appliesFilter() {
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Apply filter")).click();
  }

  @Then("the business KPIs show utilization {string}")
  public void showsUtilization(String value) {
    assertThat(card("Utilization")).containsText(value);
  }

  @Then("the business KPIs show {string} uses per day")
  public void showsUsesPerDay(String value) {
    assertThat(card("Uses per day")).containsText(value);
  }

  @Then("the business KPIs show an average repair time of {string} hours")
  public void showsAverageRepairTime(String value) {
    assertThat(card("Average time to repair")).containsText(value + " h");
  }

  @Then("the KPI dashboard shows current availability {string} against the {string} target")
  public void showsAvailabilityAgainstTarget(String availability, String target) {
    assertThat(comparisonItem("Current availability")).containsText(availability);
    assertThat(comparisonItem("SLA target")).containsText(target);
  }

  @Then("the KPI comparison is displayed side by side")
  public void comparisonIsDisplayedSideBySide() {
    var currentBounds = comparisonItem("Current availability").boundingBox();
    var targetBounds = comparisonItem("SLA target").boundingBox();
    if (currentBounds == null || targetBounds == null) {
      throw new AssertionError("The SLA comparison values must be visible.");
    }
    Assertions.assertThat(targetBounds.x).isGreaterThan(currentBounds.x);
    Assertions.assertThat(Math.abs(targetBounds.y - currentBounds.y)).isLessThan(1.0);
  }

  @When("I reduce the viewport to a narrow width")
  public void reduceViewportToNarrowWidth() {
    page().setViewportSize(320, 900);
  }

  @Then("the KPI comparison remains visible without overflow")
  public void comparisonRemainsVisibleWithoutOverflow() {
    var current = comparisonItem("Current availability");
    var target = comparisonItem("SLA target");
    assertThat(current).isVisible();
    assertThat(target).isVisible();

    var comparisonBounds = comparison().boundingBox();
    var cardBounds = card("Fleet availability SLA").boundingBox();
    if (comparisonBounds == null || cardBounds == null) {
      throw new AssertionError("The SLA comparison must remain inside its card.");
    }
    Assertions.assertThat(comparisonBounds.x).isGreaterThanOrEqualTo(cardBounds.x);
    Assertions.assertThat(comparisonBounds.x + comparisonBounds.width)
        .isLessThanOrEqualTo(cardBounds.x + cardBounds.width + 1);
    Assertions.assertThat(
            comparison()
                .evaluate(
                    "(element) => [...element.querySelectorAll('[role=group]')].some("
                        + "(item) => item.scrollWidth > item.clientWidth)"))
        .isEqualTo(false);
  }

  @Then("the KPI dashboard reports that the SLA is breached")
  public void reportsSlaBreached() {
    assertThat(card("Fleet availability SLA")).containsText("SLA breached");
  }

  @Then("the KPI dashboard reports that the SLA is met")
  public void reportsSlaMet() {
    assertThat(card("Fleet availability SLA")).containsText("SLA met");
  }

  @Then("the KPI dashboard reports that the SLA is unavailable")
  public void reportsSlaUnavailable() {
    var slaCard = card("Fleet availability SLA");
    assertThat(slaCard).containsText("SLA unavailable");
    assertThat(slaCard).not().containsText("SLA breached");
  }

  @Then("the KPI dashboard explains that utilization uses the current fleet size")
  public void explainsUtilizationEstimate() {
    assertThat(
            page()
                .getByText(
                    "current non-retired fleet size",
                    new Page.GetByTextOptions().setExact(false)))
        .isVisible();
  }

  @Then("the KPI dashboard explains that availability is a current snapshot, not historical")
  public void explainsCurrentAvailabilitySnapshot() {
    assertThat(
            page()
                .getByText(
                    "Current fleet availability snapshot, not historical availability.",
                    new Page.GetByTextOptions().setExact(false)))
        .isVisible();
  }

  @Then("the SLA card matches the current snapshot returned by the API")
  public void matchesCurrentSnapshotFromApi() throws Exception {
    Assertions.assertThat(selectedStartDate).isNotNull();
    Assertions.assertThat(selectedEndDate).isNotNull();
    var response =
        page()
            .request()
            .get(
                E2eSupport.baseUrl()
                    + "/api/municipal/business-kpis?startDate="
                    + selectedStartDate
                    + "&endDate="
                    + selectedEndDate,
                RequestOptions.create().setHeader("Authorization", "Bearer " + authToken()));
    Assertions.assertThat(response.status()).isEqualTo(200);

    var body = JSON.readTree(response.text());
    Assertions.assertThat(body.path("hasData").asBoolean()).isFalse();
    Assertions.assertThat(body.path("message").asText())
        .isEqualTo("No data available for this period.");
    Assertions.assertThat(body.path("availabilityPercent").isNull()).isFalse();

    var slaCard = card("Fleet availability SLA");
    assertThat(slaCard).containsText(formatPercent(body.path("availabilityPercent")));
    assertThat(slaCard).containsText("SLA target");
    assertThat(slaCard).containsText(formatPercent(body.path("slaTargetPercent")));
    assertThat(slaCard)
        .containsText(body.path("slaMet").asBoolean() ? "SLA met" : "SLA breached");
    assertThat(slaCard)
        .containsText("Current fleet availability snapshot, not historical availability.");
  }

  @Then("the KPI dashboard shows {string}")
  public void showsMessage(String message) {
    assertThat(page().getByText(message, new Page.GetByTextOptions().setExact(true))).isVisible();
  }

  @Given("I am signed in as an end user without municipal access")
  public void loginAsEndUser() {
    var username = "kpi-rider-" + suffix;
    var email = username + "@example.test";
    var password = "synthetic-rider-password";
    var registration =
        page()
            .request()
            .post(
                E2eSupport.baseUrl() + "/api/registration",
                RequestOptions.create()
                    .setData(
                        Map.of(
                            "username", username,
                            "email", email,
                            "password", password)));
    Assertions.assertThat(registration.status()).isEqualTo(201);

    page().navigate(E2eSupport.baseUrl() + "/login");
    page().getByLabel("Email").fill(email);
    page().getByLabel("Password").fill(password);
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log in")).click();
    page().waitForURL("**/dashboard");
  }

  @Then("the business KPI dashboard is not available")
  public void kpiDashboardIsNotAvailable() {
    assertThat(
            page()
                .getByRole(
                    AriaRole.HEADING, new Page.GetByRoleOptions().setName("Business KPIs")))
        .hasCount(0);
  }

  @Then("the business KPI endpoint denies the end user with status {int}")
  public void kpiEndpointDeniesEndUser(int status) {
    var response =
        page()
            .request()
            .get(
                E2eSupport.baseUrl()
                    + "/api/municipal/business-kpis?startDate=2026-11-01&endDate=2026-11-03",
                RequestOptions.create().setHeader("Authorization", "Bearer " + authToken()));
    Assertions.assertThat(response.status()).isEqualTo(status);
  }

  @After("@KARTY-45")
  public void removeKpiRoute() {
    if (PlaywrightContext.page() != null) {
      page().unroute(KPIS);
    }
  }

  private void stubKpis(int status, Object body) {
    page()
        .route(
            KPIS,
            route ->
                route.fulfill(
                    new Route.FulfillOptions()
                        .setStatus(status)
                        .setContentType("application/json")
                        .setBody(JSON.writeValueAsString(body))));
  }

  private Map<String, Object> kpiResponse(
      Double utilization,
      Double usesPerDay,
      Double averageRepairTimeHours,
      Double availabilityPercent,
      long slaTargetPercent,
      boolean slaMet,
      long fleetSize,
      long availableKarts) {
    var body = new LinkedHashMap<String, Object>();
    body.put("startDate", "2026-11-01");
    body.put("endDate", "2026-11-03");
    body.put("hasData", true);
    body.put("message", null);
    body.put("utilizationPercent", utilization);
    body.put("usesPerDay", usesPerDay);
    body.put("averageRepairTimeHours", averageRepairTimeHours);
    body.put("availabilityPercent", availabilityPercent);
    body.put("slaTargetPercent", slaTargetPercent);
    body.put("slaMet", slaMet);
    body.put("fleetSize", fleetSize);
    body.put("availableKarts", availableKarts);
    return body;
  }

  private Locator card(String label) {
    return page().getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName(label));
  }

  private Locator comparison() {
    return card("Fleet availability SLA")
        .getByRole(
            AriaRole.GROUP,
            new Locator.GetByRoleOptions()
                .setName("Current availability compared with SLA target"));
  }

  private Locator comparisonItem(String label) {
    return comparison()
        .getByRole(AriaRole.GROUP, new Locator.GetByRoleOptions().setName(label));
  }

  private String authToken() {
    return (String) page().evaluate("() => sessionStorage.getItem('kartylicious.auth.token')");
  }

  private String formatPercent(JsonNode value) {
    Assertions.assertThat(value.isNull()).isFalse();
    return BigDecimal.valueOf(value.asDouble())
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        + "%";
  }

  private Page page() {
    return PlaywrightContext.page();
  }
}
