package pt.ua.kartylicious.observability;

import jakarta.servlet.http.HttpServletRequest;

public final class ExpectedBusinessRejection {
  public static final String REQUEST_ATTRIBUTE =
      ExpectedBusinessRejection.class.getName() + ".expected";

  private ExpectedBusinessRejection() {}

  public static void mark(HttpServletRequest request) {
    request.setAttribute(REQUEST_ATTRIBUTE, Boolean.TRUE);
  }

  public static boolean isMarked(HttpServletRequest request) {
    return Boolean.TRUE.equals(request.getAttribute(REQUEST_ATTRIBUTE));
  }
}
