package pt.ua.kartylicious.payments.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import app.getxray.xray.junit.customjunitxml.annotations.XrayTest;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestInstance.Lifecycle;
import org.junit.jupiter.api.Timeout;
import pt.ua.kartylicious.e2e.support.DatabaseResetHooks;
import pt.ua.kartylicious.e2e.support.E2eDatabaseSupport;
import pt.ua.kartylicious.e2e.support.E2ePaymentSupport;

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

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void endUserReplacesSavedCardAndSeesRefreshedMaskedDetails() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(page.getByLabel("Card number")).hasValue("");
      PlaywrightAssertions.assertThat(page.getByLabel("Expiry date")).hasValue("");
      PlaywrightAssertions.assertThat(page.getByLabel("CVC")).hasValue("");

      page.getByLabel("Card number").fill("5555 5555 5555 4444");
      page.getByLabel("Expiry date").fill("11/31");
      page.getByLabel("CVC").fill("456");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText("Payment method updated.", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Mastercard •••• 4444")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).hasCount(0);
      PlaywrightAssertions.assertThat(page.getByLabel("Card number")).hasCount(0);

      page.reload();
      PlaywrightAssertions.assertThat(page.getByText("Mastercard •••• 4444")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Expires 11/2031")).isVisible();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void cancelClearsReplacementInputsWithoutChangingTheSavedCard() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      page.getByLabel("Card number").fill("5555 5555 5555 4444");
      page.getByLabel("Expiry date").fill("11/31");
      page.getByLabel("CVC").fill("456");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel")).click();

      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(page.getByLabel("Card number")).hasCount(0);

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      PlaywrightAssertions.assertThat(page.getByLabel("Card number")).hasValue("");
      PlaywrightAssertions.assertThat(page.getByLabel("Expiry date")).hasValue("");
      PlaywrightAssertions.assertThat(page.getByLabel("CVC")).hasValue("");

      page.reload();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void sameCardRenewalRefreshesTheExpiry() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      page.getByLabel("Card number").fill("4242 4242 4242 4242");
      page.getByLabel("Expiry date").fill("12/33");
      page.getByLabel("CVC").fill("321");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText("Payment method updated.", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Expires 12/2033")).isVisible();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void rejectedReplacementPreservesThePreviousCard() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      page.getByLabel("Card number").fill("4000 0000 0000 0002");
      page.getByLabel("Expiry date").fill("12/30");
      page.getByLabel("CVC").fill("123");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();

      PlaywrightAssertions.assertThat(page.getByText("Invalid card details")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();

      page.reload();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void staleReplacementShowsRefreshMessageAndPreservesTheCard() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");
      var ifMatchSeen = new AtomicBoolean();
      page.route(
          "**/api/me/payment-method",
          route -> {
            if ("PUT".equals(route.request().method())) {
              ifMatchSeen.set(
                  route.request().headers().containsKey("if-match")
                      || route.request().headers().containsKey("If-Match"));
              route.fulfill(
                  new Route.FulfillOptions()
                      .setStatus(412)
                      .setContentType("application/json")
                      .setBody(
                          "{\"message\":\"Your payment method has changed."
                              + " Please refresh and try again.\"}"));
            } else {
              route.resume();
            }
          });

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      page.getByLabel("Card number").fill("5555 5555 5555 4444");
      page.getByLabel("Expiry date").fill("11/31");
      page.getByLabel("CVC").fill("456");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText(
                  "Your payment method has changed. Please refresh and try again.",
                  new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      assertThat(ifMatchSeen.get()).isTrue();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void outageDuringReplacementPreservesThePreviousCard() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");
      page.route(
          "**/api/me/payment-method",
          route -> {
            if ("PUT".equals(route.request().method())) {
              route.fulfill(
                  new Route.FulfillOptions()
                      .setStatus(503)
                      .setContentType("application/json")
                      .setBody(
                          "{\"message\":\"Payment service unavailable."
                              + " Please try again later.\"}"));
            } else {
              route.resume();
            }
          });

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      page.getByLabel("Card number").fill("5555 5555 5555 4444");
      page.getByLabel("Expiry date").fill("11/31");
      page.getByLabel("CVC").fill("456");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText(
                  "Payment service unavailable. Please try again later.",
                  new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void endUserConfirmsRemovalAndSeesEmptyStateAfterRefresh() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");

      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove payment method"))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText("Remove payment method?", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(
              page.getByText(
                  "You will need to add a payment method before making a new reservation"
                      + " or starting an immediate ride.",
                  new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove").setExact(true))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText(
                  "Payment method removed.", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No payment method saved.")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).hasCount(0);
      PlaywrightAssertions.assertThat(
              page.getByText("Remove payment method?", new Page.GetByTextOptions().setExact(true)))
          .hasCount(0);

      page.reload();
      PlaywrightAssertions.assertThat(page.getByText("No payment method saved.")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Saved payment method")).hasCount(0);
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void cancelRemovalPreservesTheSavedCard() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");

      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove payment method"))
          .click();
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel").setExact(true))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText("Remove payment method?", new Page.GetByTextOptions().setExact(true)))
          .hasCount(0);
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();

      page.reload();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No payment method saved.")).hasCount(0);
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void staleRemovalShowsRefreshMessageAndPreservesTheCard() {
    try (var page = browser.newPage()) {
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");
      var ifMatchSeen = new AtomicBoolean();
      page.route(
          "**/api/me/payment-method",
          route -> {
            if ("DELETE".equals(route.request().method())) {
              ifMatchSeen.set(
                  route.request().headers().containsKey("if-match")
                      || route.request().headers().containsKey("If-Match"));
              route.fulfill(
                  new Route.FulfillOptions()
                      .setStatus(412)
                      .setContentType("application/json")
                      .setBody(
                          "{\"message\":\"Your payment method has changed."
                              + " Please refresh and try again.\"}"));
            } else {
              route.resume();
            }
          });

      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove payment method"))
          .click();
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove").setExact(true))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText(
                  "Your payment method has changed. Please refresh and try again.",
                  new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(page.getByText("Payment method removed.")).hasCount(0);
      assertThat(ifMatchSeen.get()).isTrue();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  void expiredCardCanBeRemovedWithIfMatch() {
    try (var page = browser.newPage()) {
      var ifMatchSeen = new AtomicBoolean();
      page.route(
          "**/api/me/payment-method",
          route -> {
            if ("GET".equals(route.request().method())) {
              route.fulfill(
                  new Route.FulfillOptions()
                      .setStatus(200)
                      .setHeaders(java.util.Map.of("ETag", "\"expired-card-0\""))
                      .setContentType("application/json")
                      .setBody(
                          "{\"brand\":\"Visa\",\"lastFourDigits\":\"4242\","
                              + "\"expiryMonth\":1,\"expiryYear\":2020,\"expired\":true}"));
            } else if ("DELETE".equals(route.request().method())) {
              var headers = route.request().headers();
              var ifMatch =
                  headers.containsKey("if-match")
                      ? headers.get("if-match")
                      : headers.get("If-Match");
              ifMatchSeen.set("\"expired-card-0\"".equals(ifMatch));
              route.fulfill(new Route.FulfillOptions().setStatus(204));
            } else {
              route.resume();
            }
          });
      openPaymentSettings(page);

      PlaywrightAssertions.assertThat(page.getByText("Visa •••• 4242")).isVisible();
      PlaywrightAssertions.assertThat(
              page.getByText("Expired", new Page.GetByTextOptions().setExact(true)))
          .isVisible();

      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove payment method"))
          .click();
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove").setExact(true))
          .click();

      PlaywrightAssertions.assertThat(
              page.getByText(
                  "Payment method removed.", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No payment method saved.")).isVisible();
      assertThat(ifMatchSeen.get()).isTrue();
    }
  }

  @Test
  @Timeout(90)
  @Requirement({ "KARTY-42", "BR7" })
  void missingCardBlocksReservationUntilSavedAndManuallyRetried() throws Exception {
    try (var page = browser.newPage()) {
      new DatabaseResetHooks().resetFleetState();
      registerAndOpenDashboard(page);
      var bookingSubmissions = trackBookingSubmissions(page);

      attemptReservation(page);

      PlaywrightAssertions.assertThat(page.getByText("Add a payment method first.")).isVisible();
      PlaywrightAssertions.assertThat(
              page.getByRole(
                  AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel").setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(
              page.getByRole(
                  AriaRole.BUTTON,
                  new Page.GetByRoleOptions().setName("Go to Payment Settings")))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No active trips.")).isVisible();
      PlaywrightAssertions.assertThat(
              kartCard(page, "K-101")
                  .getByText("Available", new Locator.GetByTextOptions().setExact(true)))
          .isVisible();
      assertThat(bookingSubmissions.get()).isZero();

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel").setExact(true))
          .click();
      PlaywrightAssertions.assertThat(page.getByText("Add a payment method first.")).hasCount(0);
      PlaywrightAssertions.assertThat(
              kartCard(page, "K-101")
                  .getByRole(
                      AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Select kart")))
          .isVisible();
      assertThat(bookingSubmissions.get()).isZero();

      attemptReservation(page);
      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Go to Payment Settings"))
          .click();
      page.waitForURL("**/settings/payment");
      saveCard(page, "4242 4242 4242 4242", "12/34", "123");
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Back to dashboard"))
          .click();
      page.waitForURL("**/dashboard");

      attemptReservation(page);

      PlaywrightAssertions.assertThat(
              page.getByText("Booking confirmed.", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(
              page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Active trips"))
                  .getByText("K-101", new Locator.GetByTextOptions().setExact(true)))
          .isVisible();
      assertThat(bookingSubmissions.get()).isEqualTo(1);
    }
  }

  @Test
  @Timeout(90)
  @Requirement({ "KARTY-42", "BR7" })
  void declinedCardBlocksReservationAndUpdatingTheCardAllowsManualRecovery()
      throws Exception {
    try (var page = browser.newPage()) {
      new DatabaseResetHooks().resetFleetState();
      openPaymentSettings(page);
      saveCard(page, "4000 0000 0000 9995", "12/34", "123");

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Back to dashboard"))
          .click();
      page.waitForURL("**/dashboard");

      attemptReservation(page);

      PlaywrightAssertions.assertThat(
              page.getByText(
                  "Update your payment method", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(
              page.getByRole(
                  AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel").setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No active trips.")).isVisible();
      PlaywrightAssertions.assertThat(
              kartCard(page, "K-101")
                  .getByText("Available", new Locator.GetByTextOptions().setExact(true)))
          .isVisible();

      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Go to Payment Settings"))
          .click();
      page.waitForURL("**/settings/payment");
      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      page.getByLabel("Card number").fill("4242 4242 4242 4242");
      page.getByLabel("Expiry date").fill("12/34");
      page.getByLabel("CVC").fill("123");
      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"))
          .click();
      PlaywrightAssertions.assertThat(
              page.getByText(
                  "Payment method updated.", new Page.GetByTextOptions().setExact(true)))
          .isVisible();

      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Back to dashboard"))
          .click();
      page.waitForURL("**/dashboard");
      attemptReservation(page);

      PlaywrightAssertions.assertThat(
              page.getByText("Booking confirmed.", new Page.GetByTextOptions().setExact(true)))
          .isVisible();
      PlaywrightAssertions.assertThat(
              page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Active trips"))
                  .getByText("K-101", new Locator.GetByTextOptions().setExact(true)))
          .isVisible();
    }
  }

  @Test
  @Timeout(60)
  @Requirement({ "KARTY-42", "BR7" })
  void expiredCardBlocksReservationBeforeSubmitting() throws Exception {
    try (var page = browser.newPage()) {
      new DatabaseResetHooks().resetFleetState();
      registerAndOpenDashboard(page);
      page.route(
          "**/api/me/payment-method",
          route -> {
            if ("GET".equals(route.request().method())) {
              route.fulfill(
                  new Route.FulfillOptions()
                      .setStatus(200)
                      .setContentType("application/json")
                      .setHeaders(java.util.Map.of("ETag", "\"expired-card\""))
                      .setBody(
                          "{\"brand\":\"Visa\",\"lastFourDigits\":\"4242\","
                              + "\"expiryMonth\":1,\"expiryYear\":2020,\"expired\":true}"));
            } else {
              route.resume();
            }
          });
      var bookingSubmissions = trackBookingSubmissions(page);

      attemptReservation(page);

      PlaywrightAssertions.assertThat(
              page.getByText("Your payment method has expired. Update it first."))
          .isVisible();
      PlaywrightAssertions.assertThat(
              page.getByRole(
                  AriaRole.BUTTON,
                  new Page.GetByRoleOptions().setName("Go to Payment Settings")))
          .isVisible();
      PlaywrightAssertions.assertThat(page.getByText("No active trips.")).isVisible();
      PlaywrightAssertions.assertThat(
              kartCard(page, "K-101")
                  .getByText("Available", new Locator.GetByTextOptions().setExact(true)))
          .isVisible();
      assertThat(bookingSubmissions.get()).isZero();
    }
  }

  @Test
  @Timeout(90)
  @Requirement({"KARTY-42", "BR7"})
  @XrayTest(summary = "KARTY-42: Immediate ride retry is manual after card replacement")
  void immediateRideRequiresManualRetryAfterReplacingDeclinedCard() throws Exception {
    try (var page = browser.newPage()) {
      new DatabaseResetHooks().resetFleetState();
      openPaymentSettings(page);
      saveCard(page, "4000 0000 0000 0051", "12/34", "123");
      var attempts = new AtomicInteger();
      page.onRequest(request -> {
        if (request.method().equals("POST") && request.url().endsWith("/api/rides")) {
          attempts.incrementAndGet();
        }
      });
      var back =
          page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Back to dashboard"));
      var hub =
          page.getByRole(
                  AriaRole.NAVIGATION,
                  new Page.GetByRoleOptions().setName("Municipal hubs"))
              .getByRole(AriaRole.BUTTON)
              .filter(new Locator.FilterOptions().setHasText("Central Square"));
      var start =
          kartCard(page, "K-101")
              .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Start Ride"));
      back.click();
      hub.click();
      start.click();
      PlaywrightAssertions.assertThat(page.getByText("Update your payment method")).isVisible();
      page.getByRole(
              AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Go to Payment Settings"))
          .click();
      replaceCard(page, new SyntheticCard("4242 4242 4242 4242", "12/34", "123"));
      back.click();
      hub.click();
      PlaywrightAssertions.assertThat(start).isEnabled();
      assertThat(attempts.get()).isEqualTo(1);
      start.click();
      PlaywrightAssertions.assertThat(page.getByRole(AriaRole.BUTTON,
          new Page.GetByRoleOptions().setName("End Ride"))).isVisible();
      assertThat(attempts.get()).isEqualTo(2);
    }
  }

  @Test
  @Requirement("KARTY-42")
  @Timeout(60)
  @XrayTest(summary = "KARTY-42: Reserved ride starts after card removal")
  void reservedRideStartsAfterRemovingTheCard() throws Exception {
    try (var page = browser.newPage()) {
      new DatabaseResetHooks().resetFleetState();
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/34", "123");
      var back = page.getByRole(AriaRole.BUTTON,
          new Page.GetByRoleOptions().setName("Back to dashboard"));
      back.click();
      attemptReservation(page);
      PlaywrightAssertions.assertThat(page.getByText("Booking confirmed.")).isVisible();
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Payment Settings"))
          .click();
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove payment method"))
          .click();
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove").setExact(true))
          .click();
      PlaywrightAssertions.assertThat(page.getByText("Payment method removed.")).isVisible();
      E2eDatabaseSupport.makeReservationCurrent("K-101");
      back.click();
      page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Active trips"))
          .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Start Ride")).click();
      PlaywrightAssertions.assertThat(page.getByRole(AriaRole.BUTTON,
          new Page.GetByRoleOptions().setName("End Ride"))).isVisible();
    }
  }

  @Test
  @Timeout(60)
  @Requirement("KARTY-42")
  @XrayTest(summary = "KARTY-42: Stale tab cannot remove an updated card")
  void staleTabCannotRemoveTheCardUpdatedInAnotherTab() {
    try (var context = browser.newContext()) {
      var page = context.newPage();
      openPaymentSettings(page);
      saveCard(page, "4242 4242 4242 4242", "12/30", "123");
      // Opening from the signed-in tab copies its session storage, as duplicating a tab does.
      var stale = page.waitForPopup(() -> page.evaluate("() => { window.open(location.href) }"));
      PlaywrightAssertions.assertThat(stale.getByText("Visa •••• 4242")).isVisible();
      stale.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove payment method"))
          .click();

      replaceCard(page, new SyntheticCard("5555 5555 5555 4444", "11/31", "456"));
      PlaywrightAssertions.assertThat(page.getByText("Mastercard •••• 4444")).isVisible();

      stale.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Remove").setExact(true))
          .click();
      PlaywrightAssertions.assertThat(stale.getByText(
          "Your payment method has changed. Please refresh and try again.")).isVisible();
      stale.reload();
      PlaywrightAssertions.assertThat(stale.getByText("Mastercard •••• 4444")).isVisible();
    }
  }

  private void saveCard(Page page, String number, String expiry, String cvc) {
    page.getByLabel("Card number").fill(number);
    page.getByLabel("Expiry date").fill(expiry);
    page.getByLabel("CVC").fill(cvc);
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save payment method"))
        .click();
    PlaywrightAssertions.assertThat(
            page.getByText("Payment method saved.", new Page.GetByTextOptions().setExact(true)))
        .isVisible();
  }

  private void replaceCard(Page page, SyntheticCard card) {
    var update =
        page.getByRole(
            AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Update payment method"));
    update.click();
    page.getByLabel("Card number").fill(card.number());
    page.getByLabel("Expiry date").fill(card.expiry());
    page.getByLabel("CVC").fill(card.cvc());
    update.click();
    PlaywrightAssertions.assertThat(page.getByText("Payment method updated.")).isVisible();
  }

  private record SyntheticCard(String number, String expiry, String cvc) {}

  @Test
  @Timeout(60)
  @Requirement({"KARTY-42", "BR7"})
  @XrayTest(summary = "KARTY-42: Payment lookup outage blocks reservation submission")
  void paymentLookupOutageShowsFeedbackWithoutSubmittingReservation() throws Exception {
    try (var page = browser.newPage()) {
      new DatabaseResetHooks().resetFleetState();
      registerAndOpenDashboard(page);
      page.route(
          "**/api/me/payment-method",
          route -> route.fulfill(new Route.FulfillOptions().setStatus(503)));
      var submissions = trackBookingSubmissions(page);
      attemptReservation(page);
      PlaywrightAssertions.assertThat(
              page.getByText("Payment service unavailable. Please try again later."))
          .isVisible();
      assertThat(submissions.get()).isZero();
    }
  }

  private AtomicInteger trackBookingSubmissions(Page page) {
    var submissions = new AtomicInteger();
    page.onRequest(
        request -> {
          if ("POST".equals(request.method()) && request.url().endsWith("/api/bookings")) {
            submissions.incrementAndGet();
          }
        });
    return submissions;
  }

  private void attemptReservation(Page page) {
    page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Municipal hubs"))
        .getByRole(AriaRole.BUTTON)
        .filter(new Locator.FilterOptions().setHasText("Central Square"))
        .first()
        .click();
    PlaywrightAssertions.assertThat(
            kartCard(page, "K-101")
                .getByText("Available", new Locator.GetByTextOptions().setExact(true)))
        .isVisible();
    E2ePaymentSupport.submitReservation(page, "K-101");
  }

  private Locator kartCard(Page page, String kartId) {
    return page.locator(".kart-card").filter(new Locator.FilterOptions().setHasText(kartId));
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
