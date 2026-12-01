package pt.ua.kartylicious.faults.e2e;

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

public class MaintenanceTicketSteps {
  private static final String KART_ID = "K-101";
  private static final String TICKET_DESCRIPTION = "Inspect the brake cable";
  private static final String CRITICAL_DESCRIPTION = "Steering assembly failure";
  private static final String OPERATOR_PASSWORD = "synthetic-maintenance-password";
  private static final String END_USER_PASSWORD = "synthetic-reservation-password";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private Account operator;
  private Account endUser;
  private Account technician;
  private String adminToken;

  @Given("I am signed in as a maintenance operator")
  public void signInAsMaintenanceOperator() throws Exception {
    adminToken = loginAsAdmin();
    operator = createOperator("maintenance-operator");
    login(operator);
    assertThat(page().getByRole(AriaRole.HEADING,
        new Page.GetByRoleOptions().setName("Maintenance").setExact(true))).isVisible();
  }

  @When("I create a maintenance ticket for an existing mini-kart with a valid problem description and priority,")
  public void createTicketForExistingKart() {
    createTicket(TICKET_DESCRIPTION, "HIGH");
  }

  @Then("the system creates the ticket with an {string} status and assigns an SLA deadline")
  public void ticketIsOpenWithSlaDeadline(String status) {
    var ticket = ticketCard(TICKET_DESCRIPTION);
    assertThat(ticket).isVisible();
    assertThat(ticket.getByText(status, new Locator.GetByTextOptions().setExact(true))).isVisible();
    assertThat(ticket.getByText("SLA deadline", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    assertThat(ticket.getByText("Not set", new Locator.GetByTextOptions().setExact(true)))
        .hasCount(0);
  }

  @Given("I am creating a maintenance ticket,")
  public void startTicketWithoutDescription() {
    ticketForm().getByLabel("Mini-kart").selectOption(KART_ID);
    ticketForm().getByLabel("Priority").selectOption("NORMAL");
  }

  @When("I submit the form without a problem description,")
  public void submitWithoutDescription() {
    ticketForm().getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Create ticket")).click();
  }

  @Then("the system rejects the submission and displays {string}")
  public void missingDescriptionIsRejected(String message) {
    assertThat(page().getByRole(AriaRole.ALERT)).hasText(message);
  }

  @Given("an open maintenance ticket exists,")
  public void createOpenTicket() {
    createTicket(TICKET_DESCRIPTION, "NORMAL");
    assertThat(ticketCard(TICKET_DESCRIPTION).getByText("Open",
        new Locator.GetByTextOptions().setExact(true))).isVisible();
  }

  @When("I assign it to a valid Service Operator acting as a technician,")
  public void assignTicketToTechnician() throws Exception {
    technician = createOperator("maintenance-technician");
    var ticket = ticketCard(TICKET_DESCRIPTION);
    ticket.getByLabel("Assign technician").selectOption(technician.id());
    ticket.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Assign")).click();
  }

  @Then("the system saves the assignment and displays {string}")
  public void assignmentIsSaved(String message) {
    assertStatusMessage(message);
    var ticket = ticketCard(TICKET_DESCRIPTION);
    assertThat(ticket.getByText("Assigned",
        new Locator.GetByTextOptions().setExact(true))).isVisible();
    assertThat(ticket.getByText(technician.username(),
        new Locator.GetByTextOptions().setExact(true))).isVisible();
  }

  @Given("a mini-kart is available for reservations,")
  public void confirmKartIsAvailableForReservations() throws Exception {
    endUser = registerEndUser();
    logout();
    login(endUser);
    selectCentralSquare();
    assertThat(riderKart().getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Select kart").setExact(true))).isEnabled();
    logout();
    login(operator);
  }

  @When("I create a maintenance ticket marked as critical,")
  public void createCriticalTicket() {
    createTicket(CRITICAL_DESCRIPTION, "CRITICAL");
  }

  @Then("the mini-kart becomes unavailable for new reservations and its status changes to {string}.")
  public void criticalKartCannotBeReserved(String status) {
    var fleetKart = page().getByRole(AriaRole.LISTITEM,
        new Page.GetByRoleOptions().setName(KART_ID).setExact(true));
    assertThat(fleetKart).containsText("IN_MAINTENANCE");
    assertThat(ticketCard(CRITICAL_DESCRIPTION)).isVisible();

    logout();
    login(endUser);
    selectCentralSquare();
    var kart = riderKart();
    assertThat(kart.getByText(status, new Locator.GetByTextOptions().setExact(true))).isVisible();
    assertThat(kart.getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Select kart").setExact(true))).isDisabled();
  }

  private String loginAsAdmin() throws Exception {
    var email = E2eSupport.environmentOr(
        "e2e.admin.email", "E2E_ADMIN_EMAIL", "admin@kartylicious.test");
    var password = E2eSupport.environmentOr(
        "e2e.admin.password", "E2E_ADMIN_PASSWORD", "change-me-admin-pass");
    var response = page().request().post(E2eSupport.baseUrl() + "/api/auth/login",
        RequestOptions.create().setData(Map.of("user", email, "password", password)));
    org.assertj.core.api.Assertions.assertThat(response.status()).isEqualTo(200);
    return JSON.readTree(response.text()).path("token").asText();
  }

  private Account createOperator(String prefix) throws Exception {
    var suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    var username = prefix + "-" + suffix;
    var email = username + "@example.test";
    var response = page().request().post(E2eSupport.baseUrl() + "/api/admin/users",
        RequestOptions.create()
            .setHeader("Authorization", "Bearer " + adminToken)
            .setData(Map.of(
                "username", username,
                "email", email,
                "password", OPERATOR_PASSWORD,
                "role", "OPERATOR")));
    org.assertj.core.api.Assertions.assertThat(response.status()).isEqualTo(201);
    var user = JSON.readTree(response.text()).path("user");
    return new Account(user.path("id").asText(), username, email, OPERATOR_PASSWORD);
  }

  private Account registerEndUser() throws Exception {
    var suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    var username = "maintenance-rider-" + suffix;
    var email = username + "@example.test";
    var response = page().request().post(E2eSupport.baseUrl() + "/api/registration",
        RequestOptions.create().setData(Map.of(
            "username", username,
            "email", email,
            "password", END_USER_PASSWORD)));
    org.assertj.core.api.Assertions.assertThat(response.status()).isEqualTo(201);
    return new Account("", username, email, END_USER_PASSWORD);
  }

  private void login(Account account) {
    page().navigate(E2eSupport.baseUrl() + "/login");
    page().getByLabel("Email").fill(account.email());
    page().getByLabel("Password").fill(account.password());
    page().getByRole(AriaRole.BUTTON,
        new Page.GetByRoleOptions().setName("Log in").setExact(true)).click();
    page().waitForURL("**/dashboard");
  }

  private void logout() {
    page().getByRole(AriaRole.BUTTON,
        new Page.GetByRoleOptions().setName("Logout").setExact(true)).click();
    page().waitForURL("**/login");
  }

  private void createTicket(String description, String priority) {
    var form = ticketForm();
    form.getByLabel("Mini-kart").selectOption(KART_ID);
    form.getByLabel("Problem description").fill(description);
    form.getByLabel("Priority").selectOption(priority);
    form.getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Create ticket")).click();
  }

  private void selectCentralSquare() {
    page().getByRole(AriaRole.NAVIGATION,
        new Page.GetByRoleOptions().setName("Municipal hubs"))
        .getByRole(AriaRole.BUTTON).filter(new Locator.FilterOptions().setHasText("Central Square"))
        .click();
  }

  private Locator ticketForm() {
    return page().getByRole(AriaRole.FORM,
        new Page.GetByRoleOptions().setName("Create maintenance ticket").setExact(true));
  }

  private Locator ticketCard(String description) {
    return page().getByRole(AriaRole.LISTITEM)
        .filter(new Locator.FilterOptions().setHasText(description));
  }

  private Locator riderKart() {
    return page().getByRole(AriaRole.ARTICLE,
        new Page.GetByRoleOptions().setName(KART_ID).setExact(true));
  }

  private void assertStatusMessage(String message) {
    assertThat(page().getByRole(AriaRole.STATUS)
        .filter(new Locator.FilterOptions().setHasText(message))).hasText(message);
  }

  private Page page() {
    return PlaywrightContext.page();
  }

  private record Account(String id, String username, String email, String password) {}
}
