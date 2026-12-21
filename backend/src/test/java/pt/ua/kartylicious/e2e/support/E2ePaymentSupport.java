package pt.ua.kartylicious.e2e.support;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.RequestOptions;
import java.util.Map;

public final class E2ePaymentSupport {
  private E2ePaymentSupport() {}

  public static void saveApprovedCard(Page page) {
    saveCard(page, "4242 4242 4242 4242", "12", "2099", "123");
  }

  public static void saveDeclinedCard(Page page, String number) {
    saveCard(page, number, "12", "2099", "123");
  }

  private static void saveCard(
      Page page, String number, String expiryMonth, String expiryYear, String cvc) {
    var token = page.evaluate("sessionStorage.getItem('kartylicious.auth.token')");
    var response =
        page.request()
            .post(
                E2eSupport.baseUrl() + "/api/me/payment-method",
                RequestOptions.create()
                    .setHeader("Authorization", "Bearer " + token)
                    .setData(
                        Map.of(
                            "number", number,
                            "expiryMonth", Integer.parseInt(expiryMonth),
                            "expiryYear", Integer.parseInt(expiryYear),
                            "cvc", cvc)));
    if (response.status() != 201) {
      throw new IllegalStateException(
          "Could not provision synthetic payment method: HTTP " + response.status());
    }
  }
}
