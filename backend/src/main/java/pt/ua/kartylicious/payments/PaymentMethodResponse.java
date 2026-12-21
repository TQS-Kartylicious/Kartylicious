package pt.ua.kartylicious.payments;

public record PaymentMethodResponse(
    String brand,
    String lastFourDigits,
    int expiryMonth,
    int expiryYear,
    boolean expired) {}
