package pt.ua.kartylicious.config;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;

class OpenApiConfigurationTest {

  @Requirement("KARTY-34")
  @Test
  void openApiDoesNotRequireAuthenticationToReadTheSpecification() {
    var openApi = new OpenApiConfiguration().kartyliciousOpenApi();

    assertNotNull(openApi.getComponents().getSecuritySchemes().get("bearerAuth"));
    assertNull(openApi.getSecurity());
  }
}
