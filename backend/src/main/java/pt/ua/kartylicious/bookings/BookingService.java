package pt.ua.kartylicious.bookings;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.bookings.port.BookingRepository;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartReservationResult;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.municipal.MunicipalRulesService;
import pt.ua.kartylicious.payments.DepositAuthorizationService;
import pt.ua.kartylicious.payments.DepositAmount;
import pt.ua.kartylicious.payments.PaymentAttemptService;
import pt.ua.kartylicious.payments.PaymentAttemptState;
import pt.ua.kartylicious.payments.PaymentAttemptType;
import pt.ua.kartylicious.payments.PaymentTransactionRunner;
import pt.ua.kartylicious.payments.persistence.PaymentAttemptEntity;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import pt.ua.kartylicious.rides.FareCalculator;

@Service
public class BookingService {
  private final FareCalculator fareCalculator;
  private final HubRepository hubRepository;
  private final BookingRepository bookingRepository;
  private final UserAccountRepository userAccountRepository;
  private final ReservationLifecycleService reservationLifecycleService;
  private final MunicipalRulesService municipalRules;
  private final PaymentAttemptService attempts;
  private final DepositAuthorizationService deposits;
  private final PaymentPort paymentPort;
  private final PaymentTransactionRunner transactions;
  private final Clock clock;

  public BookingService(
      FareCalculator fareCalculator,
      HubRepository hubRepository,
      BookingRepository bookingRepository,
      UserAccountRepository userAccountRepository,
      ReservationLifecycleService reservationLifecycleService,
      MunicipalRulesService municipalRules,
      PaymentAttemptService attempts,
      DepositAuthorizationService deposits,
      PaymentPort paymentPort,
      PaymentTransactionRunner transactions,
      Clock clock) {
    this.fareCalculator = fareCalculator;
    this.hubRepository = hubRepository;
    this.bookingRepository = bookingRepository;
    this.userAccountRepository = userAccountRepository;
    this.reservationLifecycleService = reservationLifecycleService;
    this.municipalRules = municipalRules;
    this.attempts = attempts;
    this.deposits = deposits;
    this.paymentPort = paymentPort;
    this.transactions = transactions;
    this.clock = clock;
  }

  public BookingResponse book(BookingRequest request, UUID userId, String idempotencyKey) {
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      throw new BookingValidationException("An Idempotency-Key header is required.");
    }
    validateDuration(request.startsAt(), request.endsAt());
    long depositAmountMinor;
    try {
      depositAmountMinor =
          DepositAmount.toMinorUnits(
              request.depositAmount() == null ? DepositAmount.DEFAULT : request.depositAmount());
    } catch (IllegalArgumentException exception) {
      throw new BookingValidationException(exception.getMessage());
    }
    var startsAt = atStoragePrecision(request.startsAt());
    var endsAt = atStoragePrecision(request.endsAt());
    if (!endsAt.isAfter(startsAt)) {
      throw new BookingValidationException("Booking duration must be positive.");
    }
    var payloadHash =
        payloadHash(request.hubId(), request.kartId(), startsAt, endsAt, depositAmountMinor);

    var attempt =
        attempts
            .findByKey(userId, idempotencyKey)
            .orElse(null);
    if (attempt != null
        && (!attempt.getPayloadHash().equals(payloadHash)
            || attempt.getType() != PaymentAttemptType.BOOKING)) {
      throw new PaymentAttemptService.IdempotencyConflictException();
    }

    if (attempt == null) {
      var proposedAttemptId = UUID.randomUUID();
      attempt =
          transactions.write(
              () -> {
                // Re-check inside the transaction to close the concurrent retry window.
                var existing = attempts.findByKey(userId, idempotencyKey).orElse(null);
                if (existing != null) {
                  return existing;
                }
                validateAndClaim(request.hubId(), request.kartId(), userId, startsAt, endsAt);
                var created =
                    attempts.createOrResume(
                        userId,
                        idempotencyKey,
                        payloadHash,
                        PaymentAttemptType.BOOKING,
                        request.hubId(),
                        request.kartId(),
                        depositAmountMinor,
                        proposedAttemptId);
                return attempts.attachBooking(created.getId(), UUID.randomUUID());
              });
    }

    if (attempt.getState() == PaymentAttemptState.FINALIZED) {
      return bookingRepository
          .findById(attempt.getBookingId())
          .map(booking -> toResponse(booking, "Booking confirmed."))
          .orElseThrow(() -> new BookingValidationException("Booking not found."));
    }
    if (attempt.getState() == PaymentAttemptState.DECLINED
        || attempt.getState() == PaymentAttemptState.COMPENSATED) {
      throw new DepositAuthorizationException();
    }

    var outcome = deposits.authorize(attempt.getId());
    if (!outcome.result().authorized()) {
      releaseClaim(attempt);
      var message = outcome.result().requiresCustomerAction()
          ? "Payment authentication is required before the booking can be confirmed."
          : outcome.result().unknown()
              ? "Payment authorization is pending confirmation."
              : "The security deposit could not be authorized.";
      throw new DepositAuthorizationException(
          message,
          outcome.result().requiresCustomerAction(),
          outcome.result().unknown(),
          outcome.result().clientSecret());
    }

    return finalizeBooking(attempt, request, outcome.authorization().getId());
  }

  @Transactional
  public List<BookingResponse> activeBookings(UUID userId) {
    return reservationLifecycleService.activeByUser(userId).stream()
        .map(booking -> toResponse(booking, null))
        .toList();
  }

  public BookingResponse cancel(UUID bookingId, UUID userId) {
    return toResponse(
        reservationLifecycleService.cancel(bookingId, userId), "Reservation cancelled.");
  }

  private BookingResponse finalizeBooking(
      PaymentAttemptEntity attempt, BookingRequest request, UUID authorizationId) {
    try {
      return transactions.write(
          () -> {
            var locked = attempts.lock(attempt.getId());
            if (locked.getState() == PaymentAttemptState.FINALIZED) {
              return bookingRepository
                  .findById(locked.getBookingId())
                  .map(booking -> toResponse(booking, "Booking confirmed."))
                  .orElseThrow();
            }
            if (locked.getState() == PaymentAttemptState.AUTHORIZED) {
              locked.transitionTo(PaymentAttemptState.FINALIZATION_PENDING, clock.instant());
            } else if (locked.getState() != PaymentAttemptState.FINALIZATION_PENDING) {
              throw new IllegalStateException(
                  "Cannot finalize a booking from " + locked.getState() + ".");
            }
            if (hubRepository.reserveKart(locked.getHubId(), locked.getKartId())
                != KartReservationResult.RESERVED) {
              throw new KartUnavailableException();
            }
            var booking =
                new Booking(
                    locked.getBookingId(),
                    locked.getUserId(),
                    request.hubId(),
                    request.kartId(),
                    atStoragePrecision(request.startsAt()),
                    atStoragePrecision(request.endsAt()),
                    BookingStatus.ACTIVE);
            bookingRepository.save(booking);
            locked.transitionTo(PaymentAttemptState.FINALIZED, clock.instant());
            return toResponse(booking, "Booking confirmed.");
          });
    } catch (RuntimeException exception) {
      compensate(attempt, authorizationId);
      throw exception;
    }
  }

  private void compensate(PaymentAttemptEntity attempt, UUID authorizationId) {
    try {
      transactions.writeVoid(
          () -> {
            var locked = attempts.lock(attempt.getId());
            if (locked.getState() == PaymentAttemptState.FINALIZATION_PENDING) {
              locked.transitionTo(PaymentAttemptState.COMPENSATION_PENDING, clock.instant());
            }
          });
      if (authorizationId != null) {
        deposits.release(attempt.getId(), authorizationId);
      }
    } finally {
      releaseClaim(attempt);
    }
  }

  private void releaseClaim(PaymentAttemptEntity attempt) {
    try {
      transactions.writeVoid(
          () ->
              hubRepository.reconcileReservedKart(
                  attempt.getKartId(),
                  reservationLifecycleService.hasUnexpiredReservationAtHub(
                      attempt.getHubId(), attempt.getKartId(), clock.instant())));
    } catch (RuntimeException ignored) {
      // The recovery worker will reconcile an unclaimed kart on the next pass.
    }
  }

  private void validateAndClaim(
      String hubId, String kartId, UUID userId, Instant startsAt, Instant endsAt) {
    var user =
        userAccountRepository
            .lockById(userId)
            .orElseThrow(() -> new BookingValidationException("User account not found."));
    if (!user.active()) {
      throw new BookingValidationException("User account is inactive.");
    }
    var activeBookings = reservationLifecycleService.activeByKart(hubId, kartId);
    var elsewhere =
        reservationLifecycleService.unexpiredAtOtherHubs(hubId, kartId, clock.instant());
    var kart = findKart(hubId, kartId);
    if (!isBookable(kart, !activeBookings.isEmpty() || !elsewhere.isEmpty())) {
      throw new KartUnavailableException();
    }
    if (Stream.concat(activeBookings.stream(), elsewhere.stream())
        .anyMatch(existing -> overlaps(existing, startsAt, endsAt))) {
      throw new KartUnavailableException(true);
    }
    if (!paymentPortHasMethod(userId)) {
      throw new DepositAuthorizationException("Add a payment method first.");
    }
    var reservationResult = hubRepository.reserveKart(hubId, kartId);
    if (reservationResult == KartReservationResult.IN_USE) {
      throw new KartUnavailableException(true);
    }
    if (reservationResult != KartReservationResult.RESERVED) {
      throw new KartUnavailableException();
    }
  }

  private void validateDuration(Instant startsAt, Instant endsAt) {
    if (startsAt == null || endsAt == null || !endsAt.isAfter(startsAt)) {
      throw new BookingValidationException("Booking duration must be positive.");
    }
    if (!startsAt.isAfter(clock.instant())) {
      throw new BookingValidationException("Booking start time must be in the future.");
    }
    var maximumDurationMinutes = municipalRules.maximumReservationDurationMinutes();
    var duration = Duration.between(startsAt, endsAt);
    if (duration.compareTo(Duration.ofMinutes(maximumDurationMinutes)) > 0) {
      throw new BookingValidationException(
          "Maximum permitted rental duration: " + maximumDurationMinutes + " minutes");
    }
  }

  private boolean paymentPortHasMethod(UUID userId) {
    return paymentPort.hasPaymentMethod(userId);
  }

  private Kart findKart(String hubId, String kartId) {
    return hubRepository
        .findById(hubId)
        .flatMap(hub -> hub.karts().stream().filter(kart -> kart.id().equals(kartId)).findFirst())
        .orElseThrow(KartUnavailableException::new);
  }

  private boolean isBookable(Kart kart, boolean hasReservations) {
    var statusAllowsBooking =
        kart.status() == KartStatus.AVAILABLE
            || (kart.status() == KartStatus.RESERVED && hasReservations);
    return statusAllowsBooking
        && kart.active()
        && kart.batteryLevel() >= 20
        && !kart.criticalFault();
  }

  private boolean overlaps(Booking existing, Instant startsAt, Instant endsAt) {
    return startsAt.isBefore(existing.endsAt()) && endsAt.isAfter(existing.startsAt());
  }

  private Instant atStoragePrecision(Instant instant) {
    return instant.plusNanos(500).truncatedTo(ChronoUnit.MICROS);
  }

  private String payloadHash(
      String hubId, String kartId, Instant startsAt, Instant endsAt, long depositAmountMinor) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      var canonical = hubId + "|" + kartId + "|" + startsAt + "|" + endsAt;
      if (depositAmountMinor != DepositAmount.DEFAULT_MINOR) {
        canonical += "|" + depositAmountMinor;
      }
      return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private BookingResponse toResponse(Booking booking, String message) {
    var projectedCharge =
        booking.status() == BookingStatus.ACTIVE
            ? fareCalculator.projectedCharge(Duration.between(booking.startsAt(), booking.endsAt()))
            : null;
    return new BookingResponse(
        booking.id(),
        booking.hubId(),
        booking.kartId(),
        booking.startsAt(),
        booking.endsAt(),
        booking.status().name(),
        message,
        projectedCharge);
  }
}
