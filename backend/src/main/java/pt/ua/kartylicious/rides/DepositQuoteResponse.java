package pt.ua.kartylicious.rides;

import java.math.BigDecimal;

public record DepositQuoteResponse(BigDecimal depositAmount, long estimatedMinutes) {}
