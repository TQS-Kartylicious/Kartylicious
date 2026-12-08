package pt.ua.kartylicious.hubs.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import pt.ua.kartylicious.e2e.support.E2eDatabaseSupport;
import pt.ua.kartylicious.e2e.support.E2eSupport;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;
import tools.jackson.databind.json.JsonMapper;

public class RetireMiniKartSteps {
  private final String suffix = UUID.randomUUID().toString();
  private final String hubName = "Retirement hub " + suffix;
  private final String hubAddress = "Retirement address";
  private final List<String> kartIds = new ArrayList<>();
  private String hubId;

  @Given(
      "I am logged in as a Service operator and a mini-kart is in Available, Inactive, Low Battery "
          + "or in Maintenance status")
  public void loggedInWithEligibleKart() throws Exception {
    loginAsOperator();
    createHub(2);
    var kartId = "retire-" + suffix;
    registerKart(kartId);
    seedKart(kartId, "AVAILABLE", true, false, null);
  }

  @Given("a mini-kart is currently In Use or Reserved")
  public void kartsAreInUseOrReserved() throws Exception {
    loginAsOperator();
    createHub(2);
    var inUseKart = "retire-in-use-" + suffix;
    var reservedKart = "retire-reserved-" + suffix;
    registerKart(inUseKart);
    registerKart(reservedKart);
    seedKart(inUseKart, "IN_USE", true, false, null);
    seedKart(reservedKart, "RESERVED", true, true, null);
  }

  @Given("a mini-kart is already marked as Retired")
  public void retiredKartExists() throws Exception {
    loginAsOperator();
    createHub(1);
    var kartId = "retire-again-" + suffix;
    registerKart(kartId);
    seedKart(kartId, "RETIRED", false, true, "end of life");
  }

  @Given("I am retiring a mini-kart")
  public void operatorIsPreparingRetirement() throws Exception {
    loggedInWithEligibleKart();
  }

  @When("I select “Retire Vehicle” and confirm with a retirement reason,")
  public void confirmRetirement() {
    var kartId = kartIds.getFirst();
    var dialog = retirementDialog(kartId);
    dialog.getByLabel("Retirement reason").fill("end of life");
    dialog.getByRole(
        AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Confirm retirement")).click();
    assertThat(page().getByRole(AriaRole.STATUS)
        .filter(new Locator.FilterOptions().setHasText("Mini-kart retired."))).isVisible();
  }

  @When("I attempt to retire it,")
  public void attemptRetirementForInUseAndReservedKarts() {
    for (int index = 0; index < kartIds.size(); index++) {
      var kartId = kartIds.get(index);
      var dialog = retirementDialog(kartId);
      dialog.getByLabel("Retirement reason").fill("end of life");
      dialog.getByRole(
          AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Confirm retirement")).click();
      assertError("Cannot retire a mini-kart that is currently reserved or in use.");
      if (index < kartIds.size() - 1) {
        dialog.getByRole(
            AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel retirement")).click();
      }
    }
  }

  @When("I attempt to retire it again,")
  public void attemptRepeatedRetirement() {
    var kartId = kartIds.getFirst();
    var dialog = retirementDialog(kartId);
    dialog.getByLabel("Retirement reason").fill("replacement");
    dialog.getByRole(
        AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Confirm retirement")).click();
    assertError("Mini-kart is already retired.");
  }

  @When("I submit the action without providing a retirement reason,")
  public void submitWithoutReason() {
    var dialog = retirementDialog(kartIds.getFirst());
    dialog.getByRole(
        AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Confirm retirement")).click();
  }

  @Then(
      "the mini-kart’s status changes permanently to Retired, it is unassigned from its hub, "
          + "and it cannot be booked or activated again.")
  public void kartRemainsRetiredAndOutOfService() throws Exception {
    var kartId = kartIds.getFirst();
    page().reload();
    var retiredRow = kartRow(kartId);
    assertThat(retiredRow).containsText("Retired");
    assertThat(retiredRow.getByRole(
        AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Activate"))).hasCount(0);
    try (var connection = E2eDatabaseSupport.openConnection();
        var statement = connection.prepareStatement(
            "select status = 'RETIRED' and not active and hub_id is null "
                + "and retirement_reason = 'end of life' from karts where id = ?")) {
      statement.setString(1, kartId);
      try (var result = statement.executeQuery()) {
        Assertions.assertThat(result.next()).isTrue();
        Assertions.assertThat(result.getBoolean(1)).isTrue();
      }
    }
  }

  @Then(
      "the system rejects the operation and displays “Cannot retire a mini-kart that is currently "
          + "reserved or in use.”")
  public void seesInUseOrReservedError() {
    assertError("Cannot retire a mini-kart that is currently reserved or in use.");
  }

  @Then("the system rejects the operation and displays “Mini-kart is already retired.”")
  public void seesAlreadyRetiredError() {
    assertError("Mini-kart is already retired.");
  }

  @Then("the system prevents submission and displays “Retirement reason is required.”")
  public void seesMissingReasonError() {
    assertError("Retirement reason is required.");
  }

  @After("@KARTY-55")
  public void removeSyntheticRetirementData() throws Exception {
    try (var connection = E2eDatabaseSupport.openConnection()) {
      for (var kartId : kartIds) {
        deleteByKart(connection.prepareStatement(
            "delete from maintenance_tickets where kart_id = ?"), kartId);
        deleteByKart(connection.prepareStatement(
            "delete from fault_reports where kart_id = ?"), kartId);
        deleteByKart(connection.prepareStatement("delete from bookings where kart_id = ?"), kartId);
        deleteByKart(connection.prepareStatement("delete from karts where id = ?"), kartId);
      }
      if (hubId != null) {
        try (var statement = connection.prepareStatement("delete from hubs where id = ?")) {
          statement.setString(1, hubId);
          statement.executeUpdate();
        }
      }
    }
  }

  private void loginAsOperator() {
    page().setDefaultTimeout(10_000);
    var email = "retire-operator-" + suffix + "@example.test";
    var password = "synthetic-retirement-password";
    var adminEmail = E2eSupport.environmentOr(
        "e2e.admin.email", "E2E_ADMIN_EMAIL", "admin@kartylicious.test");
    var adminPassword = E2eSupport.environmentOr(
        "e2e.admin.password", "E2E_ADMIN_PASSWORD", "change-me-admin-pass");
    var client = page().request();
    var login = client.post(E2eSupport.baseUrl() + "/api/auth/login", RequestOptions.create()
        .setData(Map.of("user", adminEmail, "password", adminPassword)));
    Assertions.assertThat(login.status()).isEqualTo(200);
    var token = JsonMapper.builder().build().readTree(login.text()).get("token").asText();
    var creation = client.post(E2eSupport.baseUrl() + "/api/admin/users", RequestOptions.create()
        .setHeader("Authorization", "Bearer " + token)
        .setData(Map.of("username", "retire-operator-" + suffix, "email", email,
            "password", password, "role", "OPERATOR")));
    Assertions.assertThat(creation.status()).isEqualTo(201);

    page().navigate(E2eSupport.baseUrl() + "/login");
    page().getByLabel("Email").fill(email);
    page().getByLabel("Password").fill(password);
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log in")).click();
    page().waitForURL("**/dashboard");
    assertThat(page().getByRole(
        AriaRole.HEADING, new Page.GetByRoleOptions().setName("Fleet management"))).isVisible();
  }

  private void createHub(int capacity) {
    var form = page().getByRole(AriaRole.FORM,
        new Page.GetByRoleOptions().setName("Register hub").setExact(true));
    form.getByLabel("Hub name").fill(hubName);
    form.getByLabel("Location").fill(hubAddress);
    form.getByLabel("Capacity").fill(Integer.toString(capacity));
    form.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Register hub")).click();
    assertThat(page().getByRole(AriaRole.STATUS)
        .filter(new Locator.FilterOptions().setHasText("Hub registered."))).isVisible();
    hubId = form("Register mini-kart").getByLabel("Parking hub").locator("option")
        .filter(new Locator.FilterOptions().setHasText(hubName)).getAttribute("value");
    Assertions.assertThat(hubId).isNotBlank();
  }

  private void registerKart(String kartId) {
    var form = form("Register mini-kart");
    form.getByLabel("Mini-kart identifier").fill(kartId);
    form.getByLabel("Parking hub").selectOption(hubId);
    form.getByRole(
        AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Register mini-kart")).click();
    assertThat(page().getByRole(AriaRole.STATUS)
        .filter(new Locator.FilterOptions().setHasText("Mini-kart registered."))).isVisible();
    kartIds.add(kartId);
  }

  private void seedKart(String kartId, String status, boolean active, boolean locked, String reason)
      throws Exception {
    try (var connection = E2eDatabaseSupport.openConnection();
        var statement = connection.prepareStatement("""
            update karts set status = ?, battery_level = 80, active = ?, critical_fault = false,
              locked = ?, retirement_reason = ?, hub_id = ? where id = ?
            """)) {
      statement.setString(1, status);
      statement.setBoolean(2, active);
      statement.setBoolean(3, locked);
      statement.setString(4, reason);
      statement.setString(5, "RETIRED".equals(status) ? null : hubId);
      statement.setString(6, kartId);
      Assertions.assertThat(statement.executeUpdate()).isEqualTo(1);
    }
    page().reload();
  }

  private Locator retirementDialog(String kartId) {
    var row = kartRow(kartId);
    row.getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Retire Vehicle")).click();
    return page().getByRole(AriaRole.DIALOG,
        new Page.GetByRoleOptions().setName("Retire Vehicle"));
  }

  private Locator kartRow(String kartId) {
    return page().locator("li[aria-label='" + kartId + "']").first();
  }

  private Locator form(String name) {
    return page().getByRole(
        AriaRole.FORM, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  private void assertError(String message) {
    assertThat(page().getByRole(AriaRole.ALERT)
        .filter(new Locator.FilterOptions().setHasText(message))).hasText(message);
  }

  private void deleteByKart(PreparedStatement statement, String kartId) throws Exception {
    try (statement) {
      statement.setString(1, kartId);
      statement.executeUpdate();
    }
  }

  private Page page() {
    return PlaywrightContext.page();
  }
}
