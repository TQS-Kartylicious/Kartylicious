package pt.ua.kartylicious.bookings.port;

public record PaymentMethodSummary(
    String brand, String lastFour, int expirationMonth, int expirationYear) {}
