package pt.ua.kartylicious.hubs.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;
import tools.jackson.databind.json.JsonMapper;

public class FleetDashboardSteps {
  private static final String HUBS = "**/api/operator/hubs";
  private static final String RETIRED_KARTS = "**/api/operator/retired-karts";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Given("the fleet dashboard receives mini-karts with multiple statuses")
  public void mockFleetWithMultipleStatuses() {
    stubFleet(
        List.of(
            hub(
                "central-square",
                "Central Square",
                List.of(
                    kart("K-101", 84, "AVAILABLE", true, false, true),
                    kart("K-102", 19, "LOW_BATTERY", true, false, false),
                    kart("K-103", 50, "INACTIVE", false, false, false)))),
        List.of(retiredKart("K-199")));
  }

  @Given("the fleet dashboard receives operational mini-karts assigned to a hub")
  public void mockOperationalFleet() {
    stubFleet(
        List.of(
            hub(
                "central-square",
                "Central Square",
                List.of(
                    kart("K-101", 84, "AVAILABLE", true, false, true),
                    kart("K-102", 15, "LOW_BATTERY", true, false, false)))),
        List.of());
  }

  @Given("the fleet dashboard receives no hub or retired mini-karts")
  public void mockEmptyFleet() {
    stubFleet(List.of(), List.of());
  }

  @When("the fleet dashboard is ready")
  public void reloadDashboard() {
    page().reload();
    page().waitForURL("**/dashboard");
  }

  @Then("the fleet overview shows a total of {int} registered mini-karts")
  public void showsTotal(int total) {
    assertThat(
            page()
                .getByText(
                    "Total mini-karts: " + total, new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @Then("the fleet overview shows each status count")
  public void showsEachStatusCount() {
    for (var count : List.of("Available: 1", "Low Battery: 1", "Inactive: 1", "Retired: 1")) {
      assertThat(page().getByText(count, new Page.GetByTextOptions().setExact(true))).isVisible();
    }
  }

  @Then("each operational mini-kart shows its identifier, assigned hub, battery level and availability")
  public void showsOperationalDetails() {
    var hub =
        page()
            .getByRole(
                AriaRole.ARTICLE, new Page.GetByRoleOptions().setName("Central Square"));
    assertThat(hub).isVisible();

    var available =
        hub.getByRole(AriaRole.LISTITEM, new Locator.GetByRoleOptions().setName("K-101"));
    assertThat(available).containsText("84%");
    assertThat(available).containsText("Available for reservation");

    var lowBattery =
        hub.getByRole(AriaRole.LISTITEM, new Locator.GetByRoleOptions().setName("K-102"));
    assertThat(lowBattery).containsText("15%");
    assertThat(lowBattery).containsText("Unavailable for reservation");
  }

  @Then("the fleet overview shows {string} and a total of zero")
  public void showsEmptyStateAndZero(String message) {
    assertThat(page().getByText(message, new Page.GetByTextOptions().setExact(true))).isVisible();
    assertThat(
            page()
                .getByText("Total mini-karts: 0", new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @After("@KARTY-54")
  public void removeFleetRoutes() {
    if (PlaywrightContext.page() != null) {
      page().unroute(HUBS);
      page().unroute(RETIRED_KARTS);
    }
  }

  private void stubFleet(Object hubsBody, Object retiredBody) {
    stub(HUBS, 200, hubsBody);
    stub(RETIRED_KARTS, 200, retiredBody);
  }

  private void stub(String pattern, int status, Object body) {
    page()
        .route(
            pattern,
            route ->
                route.fulfill(
                    new Route.FulfillOptions()
                        .setStatus(status)
                        .setContentType("application/json")
                        .setBody(json(body))));
  }

  private static Map<String, Object> hub(
      String id, String name, List<Map<String, Object>> karts) {
    var hub = new LinkedHashMap<String, Object>();
    hub.put("id", id);
    hub.put("name", name);
    hub.put("address", "Synthetic address");
    hub.put("capacity", Math.max(1, karts.size()));
    hub.put("occupancy", karts.size());
    hub.put("karts", karts);
    return hub;
  }

  private static Map<String, Object> kart(
      String id,
      int batteryLevel,
      String status,
      boolean active,
      boolean criticalFault,
      boolean reservable) {
    var kart = new LinkedHashMap<String, Object>();
    kart.put("id", id);
    kart.put("name", id);
    kart.put("batteryLevel", batteryLevel);
    kart.put("status", status);
    kart.put("active", active);
    kart.put("criticalFault", criticalFault);
    kart.put("locked", true);
    kart.put("reportedHubId", null);
    kart.put("reservable", reservable);
    return kart;
  }

  private static Map<String, Object> retiredKart(String id) {
    var kart = kart(id, 0, "RETIRED", false, false, false);
    kart.put("retirementReason", "end of life");
    return kart;
  }

  private static String json(Object body) {
    return JSON.writeValueAsString(body);
  }

  private static Page page() {
    return PlaywrightContext.page();
  }
}
