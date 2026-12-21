package pt.ua.kartylicious.bookings;

class BookingException extends RuntimeException {
  BookingException(String message) {
    super(message);
  }
}

class BookingValidationException extends BookingException {
  BookingValidationException(String message) {
    super(message);
  }
}

class KartUnavailableException extends BookingException {
  private final boolean expectedContention;

  KartUnavailableException() {
    this(false);
  }

  KartUnavailableException(boolean expectedContention) {
    super("The kart is no longer available.");
    this.expectedContention = expectedContention;
  }

  boolean expectedContention() {
    return expectedContention;
  }
}

class DepositAuthorizationException extends BookingException {
  private final boolean requiresCustomerAction;
  private final boolean pending;
  private final String clientSecret;

  DepositAuthorizationException() {
    this("Update your payment method", false, false, null);
  }

  DepositAuthorizationException(String message) {
    this(message, false, false, null);
  }

  DepositAuthorizationException(
      String message, boolean requiresCustomerAction, boolean pending, String clientSecret) {
    super(message);
    this.requiresCustomerAction = requiresCustomerAction;
    this.pending = pending;
    this.clientSecret = clientSecret;
  }

  boolean requiresCustomerAction() {
    return requiresCustomerAction;
  }

  boolean pending() {
    return pending;
  }

  String clientSecret() {
    return clientSecret;
  }
}

class BookingNotFoundException extends BookingException {
  BookingNotFoundException() {
    super("Reservation not found.");
  }
}

class BookingAccessDeniedException extends BookingException {
  BookingAccessDeniedException() {
    super("Access denied");
  }
}

class ReservationNotCancellableException extends BookingException {
  ReservationNotCancellableException() {
    super("Only an active, unexpired reservation can be cancelled.");
  }
}
