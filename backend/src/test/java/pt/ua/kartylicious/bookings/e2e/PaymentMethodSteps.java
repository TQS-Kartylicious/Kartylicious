package pt.ua.kartylicious.bookings.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.UUID;
import pt.ua.kartylicious.e2e.support.E2eSupport;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;

public class PaymentMethodSteps {

  private static final String PASSWORD = "strong-pass-123";

  private Page page() {
    return PlaywrightContext.page();
  }

  @Given("I am a newly registered End User without a payment method")
  public void registerEndUserWithoutPaymentMethod() {
    var unique = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    page().navigate(E2eSupport.baseUrl() + "/register");
    page().getByLabel("Username").fill("payment-e2e-" + unique);
    page().getByLabel("Email").fill("payment-e2e-" + unique + "@example.com");
    page().getByLabel("Password").fill(PASSWORD);
    page()
        .getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account"))
        .click();
    page().waitForURL("**/dashboard");
  }

  @When("I open Payment Settings")
  public void openPaymentSettings() {
    page()
        .getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Payment Settings"))
        .click();
    page().waitForURL("**/account/payment-method");
    assertThat(page().getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Payment Settings")))
        .isVisible();
  }

  @When("I save a valid Visa payment method")
  public void saveVisa() {
    page()
        .getByRole(
            AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Add payment method").setExact(true))
        .click();
    page()
        .getByRole(
            AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Save payment method").setExact(true))
        .click();
    assertThat(page().getByText("Payment method saved.", new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @When("I submit an invalid payment method setup")
  public void submitInvalidPaymentMethodSetup() {
    page()
        .route(
            "**/api/account/payment-method",
            route -> {
              if (!route.request().method().equals("PUT")) {
                route.resume();
                return;
              }
              route.fulfill(
                  new Route.FulfillOptions()
                      .setStatus(400)
                      .setContentType("application/json")
                      .setBody("{\"message\":\"Invalid payment method setup.\"}"));
            });
    page()
        .getByRole(
            AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Add payment method").setExact(true))
        .click();
    page()
        .getByRole(
            AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Save payment method").setExact(true))
        .click();
  }

  @When("I replace it with a valid Mastercard")
  public void replaceWithMastercard() {
    page()
        .getByRole(
            AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Update payment method").setExact(true))
        .click();
    page()
        .getByRole(
            AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Save payment method").setExact(true))
        .click();
  }

  @Then("the payment method is shown as Visa ending in 4242")
  public void visaSummaryIsShown() {
    assertThat(
            page()
                .getByText(
                    "Current method: Visa ending in 4242",
                    new Page.GetByTextOptions().setExact(false)))
        .isVisible();
  }

  @Then("the payment method is shown as Mastercard ending in 4444")
  public void mastercardSummaryIsShown() {
    assertThat(
        page()
            .getByText(
                "Current method: Mastercard ending in 4444",
                new Page.GetByTextOptions().setExact(false)))
        .isVisible();
  }

  @Then("the payment settings show {string}")
  public void paymentSettingsShow(String message) {
    assertThat(page().getByText(message, new Page.GetByTextOptions().setExact(true))).isVisible();
  }
}
