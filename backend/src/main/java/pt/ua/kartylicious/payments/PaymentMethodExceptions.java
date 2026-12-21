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
