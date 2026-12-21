package pt.ua.kartylicious.bookings.e2e;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import pt.ua.kartylicious.e2e.support.E2eSupport;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;

public class BookingSteps {

  private static final String PASSWORD = "strong-pass-123";
  private static final DateTimeFormatter DATE_TIME_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

  private Page page() {
    return PlaywrightContext.page();
  }

  @Given("I am logged in and viewing the hub directory for booking")
  public void registerAndOpenHubDirectory() {
    String token = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    page().navigate(E2eSupport.baseUrl() + "/register");
    page().getByLabel("Username").fill("booking-e2e-" + token);
    page().getByLabel("Email").fill("booking-e2e-" + token + "@example.com");
    page().getByLabel("Password").fill(PASSWORD);
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();
    page().waitForURL("**/dashboard");
    configurePaymentMethod();
    PlaywrightAssertions.assertThat(
            page().getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Active trips")))
        .isVisible();
  }

  @Given("the {string} mini-kart is available at the {string} municipal hub")
  public void selectAvailableKart(String kartId, String hubName) {
    page().getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Municipal hubs"))
        .getByRole(AriaRole.BUTTON)
        .filter(new Locator.FilterOptions().setHasText(hubName))
        .first()
        .click();
    PlaywrightAssertions.assertThat(
            kartCard(kartId).getByText("Available", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @When("I select the {string} mini-kart")
  public void selectKart(String kartId) {
    kartCard(kartId)
        .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Select kart"))
        .click();
  }

  @When("I choose a future start time and a duration of {int} minutes")
  public void chooseBookingWindow(int duration) {
    String start = LocalDateTime.now().plusHours(2).format(DATE_TIME_FORMATTER);
    page().getByLabel("Start time").fill(start);
    page().getByLabel("Duration (minutes)").fill(String.valueOf(duration));
  }

  @When("I confirm the booking")
  public void confirmBooking() {
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Confirm booking")).click();
  }

  @Given("the booking authorization will be declined")
  public void declineAuthorization() {
    page().route(
        "**/api/bookings",
        route -> route.fulfill(new Route.FulfillOptions()
            .setStatus(402)
            .setContentType("application/json")
            .setBody("{\"message\":\"Update your payment method\"}")));
  }

  @Then("the booking page shows {string}")
  public void seeMessage(String message) {
    PlaywrightAssertions.assertThat(
            page().getByText(message, new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @Then("the {string} mini-kart has status {string}")
  public void kartHasStatus(String kartId, String status) {
    PlaywrightAssertions.assertThat(
            kartCard(kartId).getByText(status, new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @Then("my active trips include the {string} mini-kart")
  public void activeTripsIncludeKart(String kartId) {
    Locator activeTrips =
        page().getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Active trips"));
    PlaywrightAssertions.assertThat(
            activeTrips.getByText(kartId, new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    PlaywrightAssertions.assertThat(
            activeTrips.getByText("Reserved", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @When("I dismiss the cancellation confirmation")
  public void dismissCancellation() {
    page().onceDialog(dialog -> dialog.dismiss());
    cancelReservationButton().click();
  }

  @When("I confirm cancellation for the {string} mini-kart")
  public void confirmCancellation(String kartId) {
    page().onceDialog(
        dialog -> {
          var message = dialog.message();
          dialog.accept();
          org.assertj.core.api.Assertions.assertThat(message)
              .isEqualTo("Cancel your reservation for " + kartId + "?");
        });
    cancelReservationButton().click();
  }

  @Given("the cancellation request will be rejected")
  public void rejectCancellationRequest() {
    page().route(
        "**/api/bookings/*",
        route -> {
          if (!route.request().method().equals("PATCH")) {
            route.resume();
            return;
          }
          route.fulfill(
              new Route.FulfillOptions()
                  .setStatus(409)
                  .setContentType("application/json")
                  .setBody("{\"message\":\"Only an active, unexpired reservation can be cancelled.\"}"));
        });
  }

  @Then("I cannot cancel a reservation from my active trips")
  public void noCancellationAction() {
    PlaywrightAssertions.assertThat(cancelReservationButton()).hasCount(0);
  }

  private Locator cancelReservationButton() {
    return page().getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Active trips"))
        .getByRole(
            AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Cancel Reservation").setExact(true));
  }

  private Locator kartCard(String kartId) {
    return page().locator(".kart-card").filter(new Locator.FilterOptions().setHasText(kartId));
  }

  private void configurePaymentMethod() {
    var token = page().evaluate("sessionStorage.getItem('kartylicious.auth.token')");
    var setupResponse =
        page()
            .request()
            .post(
                E2eSupport.baseUrl() + "/api/account/payment-method/setup-intent",
                RequestOptions.create().setHeader("Authorization", "Bearer " + token));
    if (setupResponse.status() != 200) {
      throw new AssertionError("Could not start the booking E2E payment setup.");
    }
    var response =
        page()
            .request()
            .put(
                E2eSupport.baseUrl() + "/api/account/payment-method",
                RequestOptions.create()
                    .setHeader("Authorization", "Bearer " + token)
                    .setData(Map.of("setupIntentId", "simsetup_visa_4242_12_2099")));
    if (response.status() != 200) {
      throw new AssertionError("Could not configure the booking E2E payment method.");
    }
  }
}
