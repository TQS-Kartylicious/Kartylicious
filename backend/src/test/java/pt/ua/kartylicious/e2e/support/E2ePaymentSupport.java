package pt.ua.kartylicious.e2e.support;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

public final class E2ePaymentSupport {
  private E2ePaymentSupport() {}

  public static void submitReservation(Page page, String kartId) {
    page.locator(".kart-card")
        .filter(new Locator.FilterOptions().setHasText(kartId))
        .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Select kart"))
        .click();
    var start = LocalDateTime.now().plusHours(2).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
    page.getByLabel("Start time").fill(start);
    page.getByLabel("Duration (minutes)").fill("30");
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Confirm booking")).click();
  }

  public static void saveApprovedCard(Page page) {
    var token = page.evaluate("sessionStorage.getItem('kartylicious.auth.token')");
    var response =
        page.request()
            .post(
                E2eSupport.baseUrl() + "/api/me/payment-method",
                RequestOptions.create()
                    .setHeader("Authorization", "Bearer " + token)
                    .setData(
                        Map.of(
                            "number", "4242 4242 4242 4242",
                            "expiryMonth", 12,
                            "expiryYear", 2099,
                            "cvc", "123")));
    if (response.status() != 201) {
      throw new IllegalStateException(
          "Could not provision synthetic payment method: HTTP " + response.status());
    }
  }
}
