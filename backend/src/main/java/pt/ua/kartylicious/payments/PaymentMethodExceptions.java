package pt.ua.kartylicious.payments;

class PaymentMethodException extends RuntimeException {
  PaymentMethodException(String message) {
    super(message);
  }
}

class InvalidCardDetailsException extends PaymentMethodException {
  InvalidCardDetailsException() {
    super("Invalid card details");
  }
}

class PaymentMethodAlreadyExistsException extends PaymentMethodException {
  PaymentMethodAlreadyExistsException() {
    super("A payment method is already saved.");
  }
}

class PaymentMethodPreconditionRequiredException extends PaymentMethodException {
  PaymentMethodPreconditionRequiredException() {
    super("An If-Match header is required.");
  }
}

class PaymentMethodPreconditionFailedException extends PaymentMethodException {
  PaymentMethodPreconditionFailedException() {
    super("Your payment method has changed. Please refresh and try again.");
  }
}
