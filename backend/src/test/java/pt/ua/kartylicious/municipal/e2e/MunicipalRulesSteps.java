package pt.ua.kartylicious.municipal.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Map;
import java.util.UUID;
import pt.ua.kartylicious.e2e.support.E2eSupport;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;
import tools.jackson.databind.json.JsonMapper;

public class MunicipalRulesSteps {
  private final String suffix = UUID.randomUUID().toString();
  private String selectedHubName;

  private Page page() {
    return PlaywrightContext.page();
  }

  @Given("I am signed in as a municipal worker")
  public void loginAsMunicipalWorker() {
    var email = "municipal-" + suffix + "@example.test";
    var password = "synthetic-municipal-password";
    var adminEmail = E2eSupport.environmentOr(
        "e2e.admin.email", "E2E_ADMIN_EMAIL", "admin@kartylicious.test");
    var adminPassword = E2eSupport.environmentOr(
        "e2e.admin.password", "E2E_ADMIN_PASSWORD", "change-me-admin-pass");
    var client = page().request();
    var login = client.post(E2eSupport.baseUrl() + "/api/auth/login", RequestOptions.create()
        .setData(Map.of("user", adminEmail, "password", adminPassword)));
    org.assertj.core.api.Assertions.assertThat(login.status()).isEqualTo(200);
    var token = JsonMapper.builder().build().readTree(login.text()).get("token").asText();
    var creation = client.post(E2eSupport.baseUrl() + "/api/admin/users", RequestOptions.create()
        .setHeader("Authorization", "Bearer " + token)
        .setData(Map.of("username", "municipal-" + suffix, "email", email,
            "password", password, "role", "MUNICIPAL_WORKER")));
    org.assertj.core.api.Assertions.assertThat(creation.status()).isEqualTo(201);

    page().navigate(E2eSupport.baseUrl() + "/login");
    page().getByLabel("Email").fill(email);
    page().getByLabel("Password").fill(password);
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log in")).click();
    page().waitForURL("**/dashboard");
    assertThat(page().getByRole(AriaRole.HEADING,
        new Page.GetByRoleOptions().setName("Rules of use"))).isVisible();
  }

  @When("I set the maximum reservation duration to {int} minutes")
  public void setMaximumDuration(int minutes) {
    page().getByLabel("Duration (minutes)").fill(String.valueOf(minutes));
  }

  @When("I save the rule")
  public void saveRule() {
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rule")).click();
  }

  @When("I set the capacity of the {string} hub to {int}")
  public void setHubCapacity(String hubName, int capacity) {
    selectedHubName = hubName;
    hub(hubName).getByLabel("Capacity").fill(String.valueOf(capacity));
  }

  @When("I save that hub capacity")
  public void saveHubCapacity() {
    hub(selectedHubName)
        .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save capacity"))
        .click();
  }

  @Then("the municipal rules page shows {string}")
  public void showsMessage(String message) {
    assertThat(page().getByText(message, new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @Then("the active maximum reservation duration is {int} minutes")
  public void activeMaximumDuration(int minutes) {
    assertThat(
            page().getByText(
                "Maximum permitted rental duration: " + minutes + " minutes",
                new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @Then("the {string} hub shows {int} of {int} spaces occupied")
  public void hubOccupancy(String hubName, int occupancy, int capacity) {
    assertThat(hub(hubName)).containsText(occupancy + " / " + capacity + " spaces occupied");
  }

  private Locator hub(String hubName) {
    return page().locator("article").filter(new Locator.FilterOptions().setHasText(hubName));
  }
}
