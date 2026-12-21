package pt.ua.kartylicious.payments;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pt.ua.kartylicious.bookings.BookingStatus;
import pt.ua.kartylicious.bookings.port.BookingRepository;
import pt.ua.kartylicious.payments.persistence.PaymentStore;
import pt.ua.kartylicious.rides.RideStatus;
import pt.ua.kartylicious.rides.port.RideRepository;

/**
 * Renews extended authorizations that would expire before an active reservation or ride is expected
 * to settle. Uses Stripe's actual capture_before, never a hard-coded lifetime.
 */
@Component
@ConditionalOnProperty(
    name = "payment.renewal.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class PaymentRenewalScheduler {
  private static final Logger LOGGER = LoggerFactory.getLogger(PaymentRenewalScheduler.class);

  private final PaymentStore store;
  private final DepositAuthorizationService authorizations;
  private final BookingRepository bookings;
  private final RideRepository rides;
  private final PaymentProperties properties;
  private final Clock clock;

  public PaymentRenewalScheduler(
      PaymentStore store,
      DepositAuthorizationService authorizations,
      BookingRepository bookings,
      RideRepository rides,
      PaymentProperties properties,
      Clock clock) {
    this.store = store;
    this.authorizations = authorizations;
    this.bookings = bookings;
    this.rides = rides;
    this.properties = properties;
    this.clock = clock;
  }

  @Scheduled(
      initialDelayString = "${payment.renewal.interval:15m}",
      fixedDelayString = "${payment.renewal.interval:15m}")
  public void renewDueAuthorizations() {
    var now = clock.instant();
    var threshold = now.plus(properties.getRenewalLead());
    for (var authorization : store.authorizationsExpiringBefore(threshold)) {
      try {
        if (!mayOutliveAuthorization(authorization.getAttemptId(), now)) {
          continue;
        }
        authorizations.renew(authorization.getAttemptId());
      } catch (RuntimeException exception) {
        LOGGER.warn(
            "Deposit renewal failed for attempt {}. The existing authorization is kept.",
            authorization.getAttemptId(),
            exception);
      }
    }
  }

  private boolean mayOutliveAuthorization(java.util.UUID attemptId, Instant now) {
    var attempt = store.findAttempt(attemptId).orElse(null);
    if (attempt == null) {
      return false;
    }
    if (attempt.getBookingId() != null) {
      var booking = bookings.findById(attempt.getBookingId()).orElse(null);
      if (booking != null
          && booking.status() == BookingStatus.ACTIVE
          && booking.endsAt().isAfter(now)) {
        return true;
      }
    }
    if (attempt.getRideId() != null) {
      var ride = rides.lockById(attempt.getRideId()).orElse(null);
      return ride != null && ride.status() == RideStatus.ACTIVE;
    }
    if (attempt.getBookingId() != null) {
      // The booking has ended, been cancelled or completed; do not renew a dead hold.
      return false;
    }
    // An authorized attempt without a booking or ride may still be finalizing.
    return attempt.getState() == PaymentAttemptState.AUTHORIZED
        || attempt.getState() == PaymentAttemptState.FINALIZATION_PENDING;
  }

  Duration lead() {
    return properties.getRenewalLead();
  }
}
