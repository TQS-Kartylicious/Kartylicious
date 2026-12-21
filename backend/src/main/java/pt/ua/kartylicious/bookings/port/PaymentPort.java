package pt.ua.kartylicious.bookings.port;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

public interface PaymentPort {
  Optional<CardTokenizationResult> tokenize(CardDetails details);

  void removeToken(String paymentToken);

  boolean authorizeSecurityDeposit(UUID userId, UUID operationId);

  DepositAuthorizationOutcome authorizeSecurityDeposit(
      UUID userId, UUID operationId, String paymentToken);

  boolean hasAuthorizedDeposit(UUID userId, UUID operationId);

  void releaseSecurityDeposit(UUID userId, UUID operationId);

  boolean captureFinalCharge(
      UUID userId, UUID authorizationId, UUID rideId, BigDecimal amount);
}
