package pt.ua.kartylicious.rides;

class RideException extends RuntimeException {
  RideException(String message) {
    super(message);
  }
}

class RideValidationException extends RideException {
  RideValidationException(String message) {
    super(message);
  }
}

class RideKartUnavailableException extends RideException {
  RideKartUnavailableException() {
    super("The kart is no longer available.");
  }
}

class LowBatteryException extends RideException {
  LowBatteryException() {
    super("Kart has low battery.");
  }
}

class ActiveRideException extends RideException {
  ActiveRideException() {
    super("Only one active trip is allowed per user.");
  }
}

class RideDepositAuthorizationException extends RideException {
  private final boolean requiresCustomerAction;
  private final String clientSecret;
  private final boolean pending;
  private final boolean retryable;

  RideDepositAuthorizationException() {
    this("Security deposit authorization failed.");
  }

  RideDepositAuthorizationException(boolean immediateRide) {
    this(immediateRide ? "Update your payment method" : "Security deposit authorization failed.");
  }

  RideDepositAuthorizationException(String message) {
    this(message, false);
  }

  RideDepositAuthorizationException(String message, boolean requiresCustomerAction) {
    this(message, requiresCustomerAction, null);
  }

  RideDepositAuthorizationException(
      String message, boolean requiresCustomerAction, String clientSecret) {
    this(message, requiresCustomerAction, clientSecret, false, false);
  }

  RideDepositAuthorizationException(
      String message,
      boolean requiresCustomerAction,
      String clientSecret,
      boolean pending,
      boolean retryable) {
    super(message);
    this.requiresCustomerAction = requiresCustomerAction;
    this.clientSecret = clientSecret;
    this.pending = pending;
    this.retryable = retryable;
  }

  boolean requiresCustomerAction() {
    return requiresCustomerAction;
  }

  String clientSecret() {
    return clientSecret;
  }

  boolean pending() {
    return pending;
  }

  boolean retryable() {
    return retryable;
  }
}

class RideNotFoundException extends RideException {
  RideNotFoundException() {
    super("Ride not found.");
  }
}

class RideAccessDeniedException extends RideException {
  RideAccessDeniedException() {
    super("Access denied");
  }
}

class RideAlreadyCompletedException extends RideException {
  RideAlreadyCompletedException() {
    super("The ride has already been completed.");
  }
}

class UnauthorizedHubException extends RideException {
  UnauthorizedHubException() {
    super("Park at an authorized hub");
  }
}

class HubFullException extends RideException {
  HubFullException() {
    super("The hub is full");
  }
}

class FinalPaymentException extends RideException {
  FinalPaymentException() {
    super("Final payment failed.");
  }
}

class VehicleLockException extends RideException {
  VehicleLockException() {
    super("The mini-kart could not be locked.");
  }
}

class RideCompletionException extends RideException {
  RideCompletionException() {
    super("The ride could not be completed.");
  }
}
