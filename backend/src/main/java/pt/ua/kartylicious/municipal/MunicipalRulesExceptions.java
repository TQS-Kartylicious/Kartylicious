package pt.ua.kartylicious.municipal;

final class MunicipalRulesExceptions {
  private MunicipalRulesExceptions() {
  }

  static class Invalid extends RuntimeException {
    Invalid(String message) {
      super(message);
    }
  }

  static class Missing extends RuntimeException {
    Missing(String message) {
      super(message);
    }
  }

  static class Conflict extends RuntimeException {
    Conflict(String message) {
      super(message);
    }
  }
}
