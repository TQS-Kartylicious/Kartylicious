package pt.ua.kartylicious.payments.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestInstance.Lifecycle;
import org.junit.jupiter.api.Timeout;

@Tag("e2e")
@TestInstance(Lifecycle.PER_CLASS)
class PaymentSettingsPlaywrightIT {

  private Playwright playwright;
  private Browser browser;

  @BeforeAll
  void launchBrowser() {
    playwright = Playwright.create();
    browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
  }

  @AfterAll
  void closeBrowser() {
    if (browser != null) {
      browser.close();
    }
    if (playwright != null) {
      playwright.close();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void unauthenticatedVisitorIsRedirectedToLogin() {
    try (var page = browser.newPage()) {
      page.navigate(baseUrl() + "/settings/payment");

      page.waitForURL("**/login");
      PlaywrightAssertions.assertThat(page).hasURL(baseUrl() + "/login");
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void endUserSavesAndRecognizesTheMaskedCardAfterRefresh() {
    try (var page = browser.newPage()) {
      registerAndOpenDashboard(page);

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Payment Settings"))
          .click();
      page.waitForURL("**/settings/payment");
      PlaywrightAssertions.assertThat(
              page.getByRole(
                  AriaRole.HEADING, new Page.GetByRoleOptions().setName("Payment Settings")))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Test environment")).isVisible();
      PlaywrightAssertions.assertThat(
              page.getByText("Payments are simulated. Use test card details only."))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No payment method saved.")).isVisible();

      page.getByLabel("Card number").fill("4242 4242 4242 4242");
      page.getByLabel("Expiry date").fill("12/34");
      page.getByLabel("CVC").fill("123");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save payment method"))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText("Payment method saved.", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(page.getByLabel("Card number")).hasCount(0);
      PlaywrightAssertions.assertThat(page.getByLabel("CVC")).hasCount(0);

      var storage =
          page.evaluate(
              "() => JSON.stringify({ local: { ...localStorage }, session: { ...sessionStorage } })");
      assertThat(String.valueOf(storage)).doesNotContain("4242424242424242");

      page.reload();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Test environment")).isVisible();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void cardInputsFormatGroupedDigitsExpiryAndExposeNumericHints() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);

      var number = page.getByLabel("Card number");
      number.fill("4000000000000002");
      PlaywrightAssertions.assertThat(number).hasValue("4000 0000 0000 0002");
      PlaywrightAssertions.assertThat(number).hasAttribute("inputmode", "numeric");

      var expiry = page.getByLabel("Expiry date");
      expiry.fill("1234");
      PlaywrightAssertions.assertThat(expiry).hasValue("12/34");
      PlaywrightAssertions.assertThat(expiry).hasAttribute("inputmode", "numeric");

      var cvc = page.getByLabel("CVC");
      cvc.fill("12a34");
      PlaywrightAssertions.assertThat(cvc).hasValue("1234");
      PlaywrightAssertions.assertThat(cvc).hasAttribute("type", "password");
      PlaywrightAssertions.assertThat(cvc).hasAttribute("inputmode", "numeric");
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void invalidDetailsShowFeedbackWithoutSubmittingOrSaving() {
    try (var page = browser.newPage()) {
      var submissions = new AtomicInteger();
      page.onRequest(
          request -> {
            if ("POST".equals(request.method())
                && request.url().endsWith("/api/me/payment-method")) {
              submissions.incrementAndGet();
            }
          });
      openPaymentSettings(page);

      page.getByLabel("Card number").fill("4242 4242 4242 4241");
      page.getByLabel("Expiry date").fill("12/34");
      page.getByLabel("CVC").fill("123");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save payment method"))
          .click();

      PlaywrightAssertions.assertThat(page.getByText("Invalid card details")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No payment method saved.")).isVisible();
      assertThat(submissions.get()).isZero();

      page.getByLabel("Card number").fill("4000 0000 0000 0002");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save payment method"))
          .click();

      PlaywrightAssertions.assertThat(page.getByText("Invalid card details")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No payment method saved.")).isVisible();
      assertThat(submissions.get()).isEqualTo(1);
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void sandboxOutageShowsTemporaryUnavailableFeedbackAndSavesNothing() {
    try (var page = browser.newPage()) {
      page.route(
          "**/api/me/payment-method",
          route -> {
            if ("POST".equals(route.request().method())) {
              route.fulfill(
                  new Route.FulfillOptions()
                      .setStatus(503)
                      .setContentType("application/json")
                      .setBody(
                          "{\"message\":\"Payment service unavailable. Please try again later.\"}"));
            } else {
              route.resume();
            }
          });
      openPaymentSettings(page);

      page.getByLabel("Card number").fill("4242 4242 4242 4242");
      page.getByLabel("Expiry date").fill("12/34");
      page.getByLabel("CVC").fill("123");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save payment method"))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText("Payment service unavailable. Please try again later."))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Invalid card details")).hasCount(0);
      PlaywrightAssertions.assertThat(page.getByText("No payment method saved.")).isVisible();
      PlaywrightAssertions.assertThat(page.getByLabel("Card number"))
          .hasValue("4242 4242 4242 4242");
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void savedExpiredCardShowsExpiredIndicator() {
    try (var page = browser.newPage()) {
      page.route(
          "**/api/me/payment-method",
          route -> {
            if ("GET".equals(route.request().method())) {
              route.fulfill(
                  new Route.FulfillOptions()
                      .setStatus(200)
                      .setContentType("application/json")
                      .setBody(
                          "{\"brand\":\"Visa\",\"lastFourDigits\":\"4242\","
                              + "\"expiryMonth\":1,\"expiryYear\":2020,\"expired\":true}"));
            } else {
              route.resume();
            }
          });
      openPaymentSettings(page);

      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(
              page.getByText("Expired", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
    }
  }

  private void openPaymentSettings(Page page) {
    registerAndOpenDashboard(page);
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Payment Settings"))
        .click();
    page.waitForURL("**/settings/payment");
  }

  private void registerAndOpenDashboard(Page page) {
    var token = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    page.navigate(baseUrl() + "/register");
    page.getByLabel("Username").fill("payment-playwright-" + token);
    page.getByLabel("Email").fill("payment-playwright-" + token + "@example.com");
    page.getByLabel("Password").fill("strong-pass-123");
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();
    page.waitForURL("**/dashboard");
  }

  private static String baseUrl() {
    var configured = System.getProperty("e2e.baseUrl", System.getenv("E2E_BASE_URL"));
    var value = configured == null || configured.isBlank() ? "http://localhost:3000" : configured;
    while (value.endsWith("/")) {
      value = value.substring(0, value.length() - 1);
    }
    return value;
  }
}
