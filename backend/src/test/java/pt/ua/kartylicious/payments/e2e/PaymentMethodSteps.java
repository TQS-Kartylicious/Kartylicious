package pt.ua.kartylicious.payments.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import pt.ua.kartylicious.e2e.support.E2eSupport;
import pt.ua.kartylicious.e2e.support.PlaywrightContext;

public class PaymentMethodSteps {
  private static final String PASSWORD = "strong-pass-123";

  private Page page() {
    return PlaywrightContext.page();
  }

  @Given("I am logged in as an End User with no saved payment method")
  public void registerAndOpenDashboard() {
    var token = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    page().navigate(E2eSupport.baseUrl() + "/register");
    page().getByLabel("Username").fill("payment-e2e-" + token);
    page().getByLabel("Email").fill("payment-e2e-" + token + "@example.com");
    page().getByLabel("Password").fill(PASSWORD);
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();
    page().waitForURL("**/dashboard");
  }

  @When("I open Payment Settings from the dashboard")
  public void openPaymentSettings() {
    page()
        .getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Payment Settings"))
        .click();
    page().waitForURL("**/settings/payment");
    PlaywrightAssertions.assertThat(
            page().getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Payment Settings")))
        .isVisible();
    PlaywrightAssertions.assertThat(page().getByText("Test environment")).isVisible();
    PlaywrightAssertions.assertThat(
            page().getByText("Payments are simulated. Use test card details only."))
        .isVisible();
  }

  @Given("my saved test card declines deposits")
  public void hasDecliningCard() {
    openPaymentSettings();
    saveSyntheticCard("4000 0000 0000 0051", "12/34", "123");
    paymentPageShows("Payment method saved.");
    returnToDashboard();
  }

  @When("I return to the dashboard from Payment Settings")
  public void returnToDashboard() {
    page()
        .getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Back to dashboard"))
        .click();
    page().waitForURL("**/dashboard");
  }

  @When("I replace the saved card with {string} expiry {string} and CVC {string}")
  public void replaceSavedCard(String number, String expiry, String cvc) {
    page()
        .getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
        .click();
    page().getByLabel("Card number").fill(number);
    page().getByLabel("Expiry date").fill(expiry);
    page().getByLabel("CVC").fill(cvc);
    page()
        .getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
        .click();
  }

  @When("I save the synthetic card {string} with expiry {string} and CVC {string}")
  public void saveSyntheticCard(String number, String expiry, String cvc) {
    page().getByLabel("Card number").fill(number);
    page().getByLabel("Expiry date").fill(expiry);
    page().getByLabel("CVC").fill(cvc);
    page()
        .getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save payment method"))
        .click();
  }

  @Then("the payment page shows {string}")
  public void paymentPageShows(String message) {
    PlaywrightAssertions.assertThat(
            page().getByText(message, new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  @Then("my saved card shows brand {string} and last four digits {string}")
  public void savedCardShows(String brand, String lastFourDigits) {
    PlaywrightAssertions.assertThat(page().getByText(brand + " •••• " + lastFourDigits))
        .isVisible();
  }

  @Then("the card form inputs are cleared")
  public void formInputsAreCleared() {
    PlaywrightAssertions.assertThat(page().getByLabel("Card number")).hasCount(0);
    PlaywrightAssertions.assertThat(page().getByLabel("CVC")).hasCount(0);
  }

  @Then("no card details are kept in browser storage")
  public void noCardDetailsInBrowserStorage() {
    var storage =
        page()
            .evaluate(
                "() => JSON.stringify({ local: { ...localStorage }, session: { ...sessionStorage } })");
    assertThat(String.valueOf(storage))
        .doesNotContain("4242424242424242")
        .doesNotContain("4242 4242 4242 4242");
  }

  @Then("no payment method is saved")
  public void noPaymentMethodIsSaved() {
    PlaywrightAssertions.assertThat(page().getByText("No payment method saved.")).isVisible();
    PlaywrightAssertions.assertThat(page().getByText("Saved payment method")).hasCount(0);
    page().reload();
    PlaywrightAssertions.assertThat(page().getByText("No payment method saved.")).isVisible();
  }

  @Then("the saved card details remain after refreshing")
  public void savedCardDetailsRemainAfterRefreshing() {
    page().reload();
    PlaywrightAssertions.assertThat(page().getByText("Visa •••• 4242")).isVisible();
    PlaywrightAssertions.assertThat(page().getByText("Test environment")).isVisible();
  }

  @Then("the replaced saved card details remain after refreshing")
  public void replacedSavedCardDetailsRemainAfterRefreshing() {
    page().reload();
    PlaywrightAssertions.assertThat(page().getByText("Mastercard •••• 4444")).isVisible();
    PlaywrightAssertions.assertThat(page().getByText("Test environment")).isVisible();
  }

  @When("I attempt to {string} without a saved payment method")
  public void attemptRentalWithoutSavedPaymentMethod(String operation) {
    if ("start an immediate ride".equals(operation)) {
      page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start Ride"))
          .first().click();
      return;
    }
    if (!"reserve a kart".equals(operation)) {
      throw new IllegalArgumentException("Unsupported rental operation: " + operation);
    }
    page()
        .locator(".kart-card")
        .filter(new Locator.FilterOptions().setHasText("K-101"))
        .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Select kart"))
        .click();
    var start =
        LocalDateTime.now()
            .plusHours(2)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
    page().getByLabel("Start time").fill(start);
    page().getByLabel("Duration (minutes)").fill("30");
    page().getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Confirm booking"))
        .click();
  }
}
