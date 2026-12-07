package pt.ua.kartylicious.faults.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Map;
import java.util.UUID;
import pt.ua.kartylicious.e2e.support.E2eDatabaseSupport;
import pt.ua.kartylicious.e2e.support.E2eSupport;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class MaintenanceTicketSteps {
  private static final String KART_ID = "K-101";
  private static final String TICKET_DESCRIPTION = "Inspect the brake cable";
  private static final String CRITICAL_DESCRIPTION = "Steering assembly failure";
  private static final String SECOND_CRITICAL_DESCRIPTION = "Second unresolved critical failure";
  private static final String OPERATOR_PASSWORD = "synthetic-maintenance-password";
  private static final String END_USER_PASSWORD = "synthetic-reservation-password";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private Account operator;
  private Account endUser;
  private Account technician;
  private Account otherOperator;
  private Account currentAccount;
  private String currentDescription = CRITICAL_DESCRIPTION;
  private int lastApiStatus;
  private String lastApiBody;
  private String adminToken;

  @Given("I am signed in as a maintenance operator")
  public void signInAsMaintenanceOperator() throws Exception {
    adminToken = loginAsAdmin();
    operator = createOperator("maintenance-operator");
    technician = createOperator("maintenance-technician");
    login(operator);
    assertThat(page().getByRole(AriaRole.HEADING,
        new Page.GetByRoleOptions().setName("Maintenance").setExact(true))).isVisible();
  }

  @When("I create a maintenance ticket for an existing mini-kart with a valid problem description and priority,")
  public void createTicketForExistingKart() {
    currentDescription = TICKET_DESCRIPTION;
    createTicket(currentDescription, "HIGH");
  }

  @Then("the system creates the ticket with an {string} status and assigns an SLA deadline")
  public void ticketIsOpenWithSlaDeadline(String status) {
    var ticket = ticketCard(currentDescription);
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
    currentDescription = TICKET_DESCRIPTION;
    createTicket(currentDescription, "NORMAL");
    assertThat(ticketCard(currentDescription).getByText("Open",
        new Locator.GetByTextOptions().setExact(true))).isVisible();
  }

  @When("I assign it to a valid Service Operator acting as a technician,")
  public void assignTicketToTechnician() {
    var ticket = ticketCard(currentDescription);
    ticket.getByLabel("Assign technician").selectOption(technician.id());
    ticket.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Assign")).click();
  }

  @Then("the system saves the assignment and displays {string}")
  public void assignmentIsSaved(String message) {
    assertStatusMessage(message);
    var ticket = ticketCard(currentDescription);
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
    currentDescription = CRITICAL_DESCRIPTION;
    createTicket(currentDescription, "CRITICAL");
  }

  @Then("the mini-kart becomes unavailable for new reservations and its status changes to {string}.")
  public void criticalKartCannotBeReserved(String status) {
    assertThat(ticketCard(currentDescription)).isVisible();

    logout();
    login(endUser);
    selectCentralSquare();
    var kart = riderKart();
    assertThat(kart.getByText(status, new Locator.GetByTextOptions().setExact(true))).isVisible();
    assertThat(kart.getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Select kart").setExact(true))).isDisabled();
  }

  @Given("a critical maintenance ticket exists for an available mini-kart with {int} percent battery")
  public void createCriticalTicketWithBattery(int batteryLevel) throws Exception {
    configureKart(batteryLevel, true);
    currentDescription = CRITICAL_DESCRIPTION;
    createTicket(currentDescription, "CRITICAL");
    assertThat(ticketCard(currentDescription).getByText("Open",
        new Locator.GetByTextOptions().setExact(true))).isVisible();
  }

  @Given("another critical maintenance ticket remains unresolved")
  public void createAnotherUnresolvedCriticalTicket() {
    createTicket(SECOND_CRITICAL_DESCRIPTION, "CRITICAL");
    assertThat(ticketCard(SECOND_CRITICAL_DESCRIPTION).getByText("Open",
        new Locator.GetByTextOptions().setExact(true))).isVisible();
  }

  @Given("the mini-kart is inactive during maintenance")
  public void markKartInactiveDuringMaintenance() throws Exception {
    try (var connection = E2eDatabaseSupport.openConnection();
        var statement = connection.prepareStatement(
            "update karts set active = false, status = 'IN_MAINTENANCE' where id = ?")) {
      statement.setString(1, KART_ID);
      statement.executeUpdate();
    }
  }

  @When("I sign in as the assigned Service Operator")
  public void signInAsAssignedServiceOperator() {
    logout();
    login(technician);
  }

  @When("I sign in as another Service Operator")
  public void signInAsAnotherServiceOperator() throws Exception {
    otherOperator = createOperator("maintenance-other-operator");
    logout();
    login(otherOperator);
  }

  @When("I record the resolution {string}")
  public void recordResolution(String resolutionDescription) {
    var ticket = currentTicket();
    ticket.getByLabel("Resolution description").fill(resolutionDescription);
    ticket.getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Close ticket")).click();
  }

  @When("I submit a blank resolution")
  public void submitBlankResolution() {
    currentTicket().getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Close ticket")).click();
  }

  @When("I attempt to close the current ticket through the API with resolution {string}")
  public void attemptToCloseThroughApi(String resolutionDescription) throws Exception {
    var token = apiToken(currentAccount);
    var ticketId = ticketId(token, currentDescription);
    var response = page().request().patch(
        E2eSupport.baseUrl() + "/api/maintenance-tickets/" + ticketId,
        RequestOptions.create()
            .setHeader("Authorization", "Bearer " + token)
            .setData(Map.of("resolutionDescription", resolutionDescription)));
    lastApiStatus = response.status();
    lastApiBody = response.text();
  }

  @Then("the maintenance API rejects closure with status {int}")
  public void maintenanceApiRejectsWithStatus(int expectedStatus) {
    org.assertj.core.api.Assertions.assertThat(lastApiStatus).isEqualTo(expectedStatus);
  }

  @Then("the maintenance API rejects closure with message {string}")
  public void maintenanceApiRejectsWithMessage(String expectedMessage) {
    org.assertj.core.api.Assertions.assertThat(
            JSON.readTree(lastApiBody).path("message").asText())
        .isEqualTo(expectedMessage);
  }

  @Then("the close ticket form is not available for the assigned ticket")
  public void closeFormIsNotAvailable() {
    var ticket = currentTicket();
    assertThat(ticket).isVisible();
    assertThat(ticket.getByLabel("Resolution description")).hasCount(0);
    assertThat(ticket.getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Close ticket"))).hasCount(0);
  }

  @Then("the maintenance ticket remains {string}")
  public void ticketRemainsWithStatus(String expectedStatus) {
    assertThat(currentTicket().getByText(expectedStatus,
        new Locator.GetByTextOptions().setExact(true))).isVisible();
  }

  @Then("the maintenance ticket is closed as {string} with a completion date")
  public void ticketIsClosedWithResolution(String expectedResolution) throws Exception {
    var persisted = persistedTicket(currentDescription);
    org.assertj.core.api.Assertions.assertThat(persisted.path("status").asText())
        .isEqualTo("Closed");
    org.assertj.core.api.Assertions.assertThat(
            persisted.path("resolutionDescription").asText())
        .isEqualTo(expectedResolution);
    org.assertj.core.api.Assertions.assertThat(persisted.path("closedAt").asText())
        .isNotBlank();
  }

  @Then("the maintenance ticket remains closed as {string}")
  public void ticketRemainsClosedWithResolution(String expectedResolution) throws Exception {
    var persisted = persistedTicket(currentDescription);
    org.assertj.core.api.Assertions.assertThat(persisted.path("status").asText())
        .isEqualTo("Closed");
    org.assertj.core.api.Assertions.assertThat(
            persisted.path("resolutionDescription").asText())
        .isEqualTo(expectedResolution);
  }

  @Then("the mini-kart is {word} for new reservations with status {string}")
  public void kartAvailabilityIs(String availability, String expectedStatus) throws Exception {
    if (endUser == null) {
      endUser = registerEndUser();
    }
    logout();
    login(endUser);
    selectCentralSquare();
    var kart = riderKart();
    assertThat(kart.getByText(expectedStatus, new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    var selectKart = kart.getByRole(AriaRole.BUTTON,
        new Locator.GetByRoleOptions().setName("Select kart").setExact(true));
    if ("available".equals(availability)) {
      assertThat(selectKart).isEnabled();
    } else if ("unavailable".equals(availability)) {
      assertThat(selectKart).isDisabled();
    } else {
      throw new AssertionError("Unknown availability expectation: " + availability);
    }
  }

  @When("the maintenance API will reject closure with {string}")
  public void maintenanceApiWillRejectWith(String message) {
    page().route("**/api/maintenance-tickets/*", route -> {
      if ("PATCH".equals(route.request().method())) {
        route.fulfill(new Route.FulfillOptions()
            .setStatus(400)
            .setContentType("application/json")
            .setBody("{\"message\":\"" + message + "\"}"));
      } else {
        route.resume();
      }
    });
  }

  @Then("the maintenance page displays {string}")
  public void maintenancePageDisplays(String message) {
    assertThat(page().getByRole(AriaRole.ALERT)).hasText(message);
  }

  @Given("an assigned maintenance ticket exists for the logged-in Service Operator for an available active mini-kart with {int} percent battery")
  public void assignedRegularTicketForLoggedInServiceOperator(int batteryLevel) throws Exception {
    createAssignedTicketForLoggedInServiceOperator(TICKET_DESCRIPTION, "HIGH", batteryLevel);
  }

  @Given("a critical maintenance ticket is assigned to the logged-in Service Operator for an available active mini-kart with {int} percent battery")
  public void assignedCriticalTicketForLoggedInServiceOperator(int batteryLevel) throws Exception {
    createAssignedTicketForLoggedInServiceOperator(
        CRITICAL_DESCRIPTION, "CRITICAL", batteryLevel);
  }

  @Given("the maintenance safety condition is {string}")
  public void applyMaintenanceSafetyCondition(String condition) {
    if ("another unresolved critical fault".equals(condition)) {
      createAnotherUnresolvedCriticalTicket();
    } else if (!"insufficient battery".equals(condition)) {
      throw new AssertionError("Unknown maintenance safety condition: " + condition);
    }
  }

  @When("the Service Operator completes the repair with resolution {string}")
  public void serviceOperatorCompletesRepair(String resolutionDescription) {
    recordResolution(resolutionDescription);
    assertStatusMessage("Maintenance ticket closed successfully.");
  }

  @When("the Service Operator submits the close form without a resolution")
  public void serviceOperatorSubmitsWithoutResolution() {
    submitBlankResolution();
  }

  @When("the Service Operator attempts to close the same maintenance ticket again with resolution {string}")
  public void serviceOperatorAttemptsRepeatClose(String resolutionDescription) throws Exception {
    attemptToCloseThroughApi(resolutionDescription);
  }

  @Then("the maintenance ticket is Closed and a completion date is recorded")
  public void ticketIsClosedWithCompletionDate() throws Exception {
    var persisted = persistedTicket(currentDescription);
    org.assertj.core.api.Assertions.assertThat(persisted.path("status").asText())
        .isEqualTo("Closed");
    org.assertj.core.api.Assertions.assertThat(persisted.path("closedAt").asText())
        .isNotBlank();
  }

  @Then("the maintenance ticket records the resolution {string}")
  public void ticketRecordsResolution(String expectedResolution) throws Exception {
    var persisted = persistedTicket(currentDescription);
    org.assertj.core.api.Assertions.assertThat(
            persisted.path("resolutionDescription").asText())
        .isEqualTo(expectedResolution);
  }

  @Then("the mini-kart remains unavailable for new reservations with status {string}")
  public void kartRemainsUnavailable(String expectedStatus) throws Exception {
    kartAvailabilityIs("unavailable", expectedStatus);
  }

  @Then("there are no remaining open tickets for the mini-kart and its critical fault is cleared")
  public void noRemainingOpenTicketsAndCriticalFaultCleared() throws Exception {
    var token = apiToken(currentAccount);
    var response = page().request().get(
        E2eSupport.baseUrl() + "/api/maintenance-tickets",
        RequestOptions.create().setHeader("Authorization", "Bearer " + token));
    org.assertj.core.api.Assertions.assertThat(response.status()).isEqualTo(200);
    for (var ticket : JSON.readTree(response.text())) {
      if (KART_ID.equals(ticket.path("kartId").asText())
          && !"Closed".equals(ticket.path("status").asText())) {
        throw new AssertionError(
            "Expected no open maintenance tickets for " + KART_ID + " but found "
                + ticket.path("status").asText());
      }
    }

    try (var connection = E2eDatabaseSupport.openConnection();
        var statement = connection.prepareStatement(
            "select critical_fault from karts where id = ?")) {
      statement.setString(1, KART_ID);
      try (var result = statement.executeQuery()) {
        org.assertj.core.api.Assertions.assertThat(result.next()).isTrue();
        org.assertj.core.api.Assertions.assertThat(result.getBoolean(1)).isFalse();
      }
    }
  }

  private void createAssignedTicketForLoggedInServiceOperator(
      String description, String priority, int batteryLevel) throws Exception {
    configureKart(batteryLevel, true);
    currentDescription = description;
    createTicket(description, priority);
    assertThat(ticketCard(description).getByText("Open",
        new Locator.GetByTextOptions().setExact(true))).isVisible();
    assignTicketToTechnician();
    assignmentIsSaved("Maintenance ticket assigned successfully.");
    logout();
    login(technician);
  }

  private void configureKart(int batteryLevel, boolean active) throws Exception {
    try (var connection = E2eDatabaseSupport.openConnection();
        var statement = connection.prepareStatement(
            "update karts set status = 'AVAILABLE', active = ?, critical_fault = false, "
                + "battery_level = ?, locked = true where id = ?")) {
      statement.setBoolean(1, active);
      statement.setInt(2, batteryLevel);
      statement.setString(3, KART_ID);
      statement.executeUpdate();
    }
  }

  private JsonNode persistedTicket(String description) throws Exception {
    var token = apiToken(currentAccount);
    var response = page().request().get(
        E2eSupport.baseUrl() + "/api/maintenance-tickets",
        RequestOptions.create().setHeader("Authorization", "Bearer " + token));
    org.assertj.core.api.Assertions.assertThat(response.status()).isEqualTo(200);
    for (var ticket : JSON.readTree(response.text())) {
      if (description.equals(ticket.path("problemDescription").asText())) {
        return ticket;
      }
    }
    throw new AssertionError("Maintenance ticket not found: " + description);
  }

  private String ticketId(String token, String description) throws Exception {
    var response = page().request().get(
        E2eSupport.baseUrl() + "/api/maintenance-tickets",
        RequestOptions.create().setHeader("Authorization", "Bearer " + token));
    org.assertj.core.api.Assertions.assertThat(response.status()).isEqualTo(200);
    for (var ticket : JSON.readTree(response.text())) {
      if (description.equals(ticket.path("problemDescription").asText())) {
        return ticket.path("id").asText();
      }
    }
    throw new AssertionError("Maintenance ticket not found: " + description);
  }

  private String apiToken(Account account) throws Exception {
    var response = page().request().post(E2eSupport.baseUrl() + "/api/auth/login",
        RequestOptions.create().setData(
            Map.of("user", account.email(), "password", account.password())));
    org.assertj.core.api.Assertions.assertThat(response.status()).isEqualTo(200);
    return JSON.readTree(response.text()).path("token").asText();
  }

  private Locator currentTicket() {
    return ticketCard(currentDescription);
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
    currentAccount = account;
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
