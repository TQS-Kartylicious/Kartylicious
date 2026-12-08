package pt.ua.kartylicious.faults.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;
import tools.jackson.databind.json.JsonMapper;

public class UnresolvedTicketsSteps {
  private static final String TICKETS = "**/api/maintenance-tickets";
  private static final String TECHNICIANS = "**/api/maintenance-technicians";
  private static final String FAULT_REPORTS = "**/api/fault-reports";
  private static final String HUBS = "**/api/operator/hubs";
  private static final String RETIRED_KARTS = "**/api/operator/retired-karts";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Given("the maintenance dashboard receives open maintenance tickets")
  public void mockOpenTickets() {
    var technicianId = UUID.fromString("99999999-9999-9999-9999-999999999999");
    stub(
        TICKETS,
        List.of(
            ticket(
                "11111111-1111-1111-1111-111111111111",
                "K-101",
                "HIGH",
                "Open",
                "Open brake inspection",
                "2099-01-02T10:00:00Z",
                null),
            ticket(
                "22222222-2222-2222-2222-222222222222",
                "K-102",
                "NORMAL",
                "Assigned",
                "Assigned steering repair",
                "2099-01-03T10:00:00Z",
                technicianId)));
    stub(
        TECHNICIANS,
        List.of(Map.of("id", technicianId.toString(), "username", "technician-alex")));
    stub(FAULT_REPORTS, List.of());
    stub(HUBS, List.of());
    stub(RETIRED_KARTS, List.of());
  }

  @Then("the maintenance section shows the affected mini-karts, priorities, assigned technicians and SLA deadlines")
  public void showsOpenTicketDetails() {
    var open = ticketCard("Open brake inspection");
    assertThat(open).isVisible();
    assertThat(open.getByText("K-101", new Locator.GetByTextOptions().setExact(true))).isVisible();
    assertThat(open.getByText("HIGH", new Locator.GetByTextOptions().setExact(true))).isVisible();
    assertThat(open.getByText("SLA deadline", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    assertThat(open.locator("time")).isVisible();

    var assigned = ticketCard("Assigned steering repair");
    assertThat(assigned).isVisible();
    assertThat(assigned.getByText("K-102", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    assertThat(assigned.getByText("NORMAL", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    assertThat(
            assigned.getByText("technician-alex", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    assertThat(assigned.getByText("SLA deadline", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    assertThat(assigned.locator("time")).isVisible();
  }

  @After("@KARTY-54")
  public void removeMaintenanceRoutes() {
    if (PlaywrightContext.page() != null) {
      page().unroute(TICKETS);
      page().unroute(TECHNICIANS);
      page().unroute(FAULT_REPORTS);
      page().unroute(HUBS);
      page().unroute(RETIRED_KARTS);
    }
  }

  private Locator ticketCard(String description) {
    return page()
        .getByRole(AriaRole.LISTITEM)
        .filter(new Locator.FilterOptions().setHasText(description));
  }

  private static Map<String, Object> ticket(
      String id,
      String kartId,
      String priority,
      String status,
      String description,
      String slaDeadline,
      UUID technicianId) {
    var ticket = new LinkedHashMap<String, Object>();
    ticket.put("id", id);
    ticket.put("reportId", null);
    ticket.put("kartId", kartId);
    ticket.put("priority", priority);
    ticket.put("status", status);
    ticket.put("openedAt", "2099-01-01T09:00:00Z");
    ticket.put("problemDescription", description);
    ticket.put("slaDeadline", slaDeadline);
    ticket.put("assignedTechnicianId", technicianId == null ? null : technicianId.toString());
    return ticket;
  }

  private void stub(String pattern, Object body) {
    page()
        .route(
            pattern,
            route ->
                route.fulfill(
                    new Route.FulfillOptions()
                        .setStatus(200)
                        .setContentType("application/json")
                        .setBody(JSON.writeValueAsString(body))));
  }

  private static Page page() {
    return PlaywrightContext.page();
  }
}
