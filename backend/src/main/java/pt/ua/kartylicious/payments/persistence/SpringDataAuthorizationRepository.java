package pt.ua.kartylicious.payments.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.kartylicious.payments.AuthorizationStatus;

interface SpringDataAuthorizationRepository
    extends JpaRepository<AuthorizationEntity, UUID> {

  Optional<AuthorizationEntity> findFirstByAttemptIdOrderByGenerationDesc(UUID attemptId);

  Optional<AuthorizationEntity> findFirstByAttemptIdAndStatusNotOrderByGenerationDesc(
      UUID attemptId, AuthorizationStatus excludedStatus);

  Optional<AuthorizationEntity> findFirstByBookingIdAndStatusNotOrderByGenerationDesc(
      UUID bookingId, AuthorizationStatus excludedStatus);

  Optional<AuthorizationEntity> findFirstByRideIdAndStatusNotOrderByGenerationDesc(
      UUID rideId, AuthorizationStatus excludedStatus);

  java.util.List<AuthorizationEntity> findByAttemptIdOrderByGenerationDesc(UUID attemptId);

  Optional<AuthorizationEntity> findByProviderAndProviderIntentId(
      String provider, String providerIntentId);

  List<AuthorizationEntity> findByStatusInAndCaptureBeforeLessThanEqual(
      List<AuthorizationStatus> statuses, Instant threshold);

  List<AuthorizationEntity> findByBookingIdAndStatusIn(
      UUID bookingId, List<AuthorizationStatus> statuses);
}
