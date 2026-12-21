package pt.ua.kartylicious.rides;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.bookings.Booking;
import pt.ua.kartylicious.bookings.ReservationLifecycleService;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.config.MunicipalRulesProperties;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartReservationResult;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.hubs.port.TelemetryPort;
import pt.ua.kartylicious.payments.AuthorizationStatus;
import pt.ua.kartylicious.payments.DepositAuthorizationService;
import pt.ua.kartylicious.payments.DepositAmount;
import pt.ua.kartylicious.payments.PaymentAttemptService;
import pt.ua.kartylicious.payments.PaymentAttemptState;
import pt.ua.kartylicious.payments.PaymentAttemptType;
import pt.ua.kartylicious.payments.PaymentTransactionRunner;
import pt.ua.kartylicious.payments.SettlementService;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentAttemptEntity;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import pt.ua.kartylicious.rides.port.RideRepository;

@Service
public class RideService {
  private static final int MINIMUM_BATTERY_LEVEL = 20;

  private final FareCalculator fareCalculator;
  private final HubRepository hubRepository;
  private final ReservationLifecycleService reservationLifecycleService;
  private final RideRepository rideRepository;
  private final UserAccountRepository userAccountRepository;
  private final PaymentPort paymentPort;
  private final TelemetryPort telemetryPort;
  private final MunicipalRulesProperties municipalRules;
  private final PaymentAttemptService attempts;
  private final DepositAuthorizationService deposits;
  private final SettlementService settlements;
  private final PaymentTransactionRunner transactions;
  private final Clock clock;

  public RideService(
      FareCalculator fareCalculator,
      HubRepository hubRepository,
      ReservationLifecycleService reservationLifecycleService,
      RideRepository rideRepository,
      UserAccountRepository userAccountRepository,
      PaymentPort paymentPort,
      TelemetryPort telemetryPort,
      MunicipalRulesProperties municipalRules,
      PaymentAttemptService attempts,
      DepositAuthorizationService deposits,
      SettlementService settlements,
      PaymentTransactionRunner transactions,
      Clock clock) {
    this.fareCalculator = fareCalculator;
    this.hubRepository = hubRepository;
    this.reservationLifecycleService = reservationLifecycleService;
    this.rideRepository = rideRepository;
    this.userAccountRepository = userAccountRepository;
    this.paymentPort = paymentPort;
    this.telemetryPort = telemetryPort;
    this.municipalRules = municipalRules;
    this.attempts = attempts;
    this.deposits = deposits;
    this.settlements = settlements;
    this.transactions = transactions;
    this.clock = clock;
  }

  public DepositQuoteResponse depositQuote(BigDecimal amount) {
    long amountMinor;
    try {
      amountMinor = DepositAmount.toMinorUnits(amount);
    } catch (IllegalArgumentException exception) {
      throw new RideValidationException(exception.getMessage());
    }
    return new DepositQuoteResponse(
        BigDecimal.valueOf(amountMinor, 2), fareCalculator.estimatedMinutes(amountMinor));
  }

  @Transactional(readOnly = true)
  public Optional<RideResponse> activeRide(UUID userId) {
    return rideRepository.findActiveByUser(userId).stream()
        .findFirst()
        .map(ride -> toResponse(ride, null));
  }

  @Transactional(readOnly = true)
  public RideReceiptResponse receipt(UUID rideId, UUID userId) {
    return rideRepository
        .findCompletedByIdAndUser(rideId, userId)
        .map(this::receipt)
        .orElseThrow(RideNotFoundException::new);
  }

  @Transactional(readOnly = true)
  public List<RideReceiptResponse> history(UUID userId) {
    return rideRepository.findCompletedByUser(userId).stream().map(this::receipt).toList();
  }

  public RideResponse start(RideRequest request, UUID userId, String idempotencyKey) {
    if (request == null || request.hubId() == null || request.kartId() == null) {
      throw new RideValidationException("Hub and kart are required.");
    }
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      throw new RideValidationException("An Idempotency-Key header is required.");
    }
    long depositAmountMinor;
    try {
      depositAmountMinor =
          DepositAmount.toMinorUnits(
              request.depositAmount() == null ? DepositAmount.DEFAULT : request.depositAmount());
    } catch (IllegalArgumentException exception) {
      throw new RideValidationException(exception.getMessage());
    }
    var payloadHash =
        payloadHash(
            request.hubId(),
            request.kartId(),
            request.bookingId(),
            request.bookingId() == null ? depositAmountMinor : 0);

    var attempt = attempts.findByKey(userId, idempotencyKey).orElse(null);
    if (attempt != null
        && (!attempt.getPayloadHash().equals(payloadHash)
            || attempt.getType() != PaymentAttemptType.IMMEDIATE_RIDE)) {
      throw new PaymentAttemptService.IdempotencyConflictException();
    }
    if (attempt != null && attempt.getState() == PaymentAttemptState.FINALIZED) {
      return rideRepository
          .lockById(attempt.getRideId())
          .map(ride -> toResponse(ride, "Ride started."))
          .orElseThrow(RideNotFoundException::new);
    }
    if (attempt != null
        && (attempt.getState() == PaymentAttemptState.DECLINED
            || attempt.getState() == PaymentAttemptState.COMPENSATED)) {
      throw new RideDepositAuthorizationException(
          "The previous deposit authorization did not succeed. Check your payment method and try "
              + "starting the ride again.",
          false,
          null,
          false,
          true);
    }

    if (attempt == null) {
      var proposedAttemptId = UUID.randomUUID();
      attempt =
          transactions.write(
              () -> {
                var existing = attempts.findByKey(userId, idempotencyKey).orElse(null);
                if (existing != null) {
                  return existing;
                }
                var reservation = prepareStart(request, userId);
                var created =
                    attempts.createOrResume(
                        userId,
                        idempotencyKey,
                        payloadHash,
                        PaymentAttemptType.IMMEDIATE_RIDE,
                        request.hubId(),
                        request.kartId(),
                        depositAmountMinor,
                        proposedAttemptId);
                if (reservation != null) {
                  created = attempts.attachBooking(created.getId(), reservation.id());
                }
                return attempts.attachRide(created.getId(), UUID.randomUUID());
              });
    }

    AuthorizationEntity reservationAuthorization = null;
    UUID authorizationId;
    if (attempt.getBookingId() != null) {
      reservationAuthorization = deposits.authorizationForBooking(attempt.getBookingId())
          .orElse(null);
      if (reservationAuthorization == null
          || reservationAuthorization.getStatus() != AuthorizationStatus.AUTHORIZED
          || (reservationAuthorization.getCaptureBefore() != null
              && !reservationAuthorization.getCaptureBefore().isAfter(clock.instant()))) {
        attempts.remember(
            attempt.getId(),
            "Reservation authorization is unavailable or expired; renewal is required.");
        throw new RideDepositAuthorizationException(
            "This reservation's deposit authorization needs renewal before the ride can start.",
            false);
      }
      authorizationId = reservationAuthorization.getId();
      attempts.markReservedAuthorization(attempt.getId(), authorizationId);
    } else {
      var outcome = deposits.authorize(attempt.getId());
      if (!outcome.result().authorized()) {
        releaseClaim(attempt);
        throw new RideDepositAuthorizationException(
            outcome.result().requiresCustomerAction()
                ? "Payment authentication is required before the ride can start."
                : outcome.result().unknown()
                    ? "Payment authorization is pending confirmation."
                    : declinedDepositMessage(attempt),
            outcome.result().requiresCustomerAction(),
            outcome.result().clientSecret(),
            outcome.result().unknown(),
            !outcome.result().requiresCustomerAction() && !outcome.result().unknown());
      }
      authorizationId = outcome.authorization().getId();
    }

    return finalizeStart(attempt, request, authorizationId);
  }

  private RideResponse finalizeStart(
      PaymentAttemptEntity attempt, RideRequest request, UUID authorizationId) {
    try {
      var ride =
          transactions.write(
              () -> {
                var locked = attempts.lock(attempt.getId());
                if (locked.getState() == PaymentAttemptState.FINALIZED) {
                  return rideRepository.lockById(locked.getRideId()).orElseThrow();
                }
                if (locked.getState() == PaymentAttemptState.AUTHORIZED) {
                  locked.transitionTo(
                      PaymentAttemptState.FINALIZATION_PENDING, clock.instant());
                } else if (locked.getState() != PaymentAttemptState.FINALIZATION_PENDING) {
                  throw new IllegalStateException(
                      "Cannot finalize a ride from " + locked.getState() + ".");
                }
                var now = clock.instant();
                if (!hubRepository.startKart(
                    locked.getHubId(), locked.getKartId(), KartStatus.RESERVED)) {
                  throw new RideKartUnavailableException();
                }
                var rideId = locked.getRideId();
                var authorizationReference =
                    locked.getBookingId() == null ? rideId : locked.getBookingId();
                var started =
                    new Ride(
                        rideId,
                        locked.getUserId(),
                        locked.getHubId(),
                        locked.getKartId(),
                        now,
                        null,
                        null,
                        null,
                        authorizationReference,
                        RideStatus.ACTIVE);
                rideRepository.save(started);
                locked.transitionTo(PaymentAttemptState.FINALIZED, clock.instant());
                return started;
              });
      if (attempt.getBookingId() != null) {
        reservationLifecycleService.completeById(attempt.getBookingId());
      }
      telemetryPort.rideStarted(ride.kartId());
      return toResponse(ride, "Ride started.");
    } catch (RuntimeException exception) {
      compensateStart(attempt, authorizationId);
      throw exception;
    }
  }

  private void compensateStart(PaymentAttemptEntity attempt, UUID authorizationId) {
    try {
      transactions.writeVoid(
          () -> {
            var locked = attempts.lock(attempt.getId());
            if (locked.getState() == PaymentAttemptState.FINALIZATION_PENDING) {
              locked.transitionTo(PaymentAttemptState.COMPENSATION_PENDING, clock.instant());
            }
          });
      if (attempt.getBookingId() == null && authorizationId != null) {
        deposits.release(attempt.getId(), authorizationId);
      } else if (attempt.getBookingId() != null) {
        // A reserved ride shares the booking's deposit. Compensate only the ride attempt and keep
        // the reservation and its authorization alive.
        transactions.writeVoid(
            () -> {
              var locked = attempts.lock(attempt.getId());
              if (locked.getState() == PaymentAttemptState.COMPENSATION_PENDING) {
                locked.transitionTo(PaymentAttemptState.COMPENSATED, clock.instant());
              }
            });
      }
    } finally {
      releaseClaim(attempt);
    }
  }

  private void releaseClaim(PaymentAttemptEntity attempt) {
    try {
      hubRepository.reconcileReservedKart(
          attempt.getKartId(),
          reservationLifecycleService.hasUnexpiredReservationAtHub(
              attempt.getHubId(), attempt.getKartId(), clock.instant()));
    } catch (RuntimeException ignored) {
      // The recovery worker will reconcile an unclaimed kart on the next pass.
    }
  }

  /** Validates and provisionally claims the kart before any provider call. */
  private Booking prepareStart(RideRequest request, UUID userId) {
    var user =
        userAccountRepository
            .lockById(userId)
            .orElseThrow(() -> new RideValidationException("User account not found."));
    if (!user.active()) {
      throw new RideValidationException("User account is inactive.");
    }
    if (!rideRepository.findActiveByUser(userId).isEmpty()) {
      throw new ActiveRideException();
    }

    var activeBookings =
        reservationLifecycleService.activeByKart(request.hubId(), request.kartId());
    var kart = findKart(request.hubId(), request.kartId());
    if (!kart.active() || kart.criticalFault()) {
      throw new RideKartUnavailableException();
    }
    if (kart.batteryLevel() < MINIMUM_BATTERY_LEVEL
        && (isEligibleStatus(kart.status()) || kart.status() == KartStatus.LOW_BATTERY)) {
      if (isEligibleStatus(kart.status())) {
        hubRepository.markKartLowBattery(request.hubId(), request.kartId());
      }
      throw new LowBatteryException();
    }
    if (!isEligibleStatus(kart.status())) {
      throw new RideKartUnavailableException();
    }

    var now = clock.instant();
    var validReservation = findValidReservation(activeBookings, userId, request.bookingId(), now);
    if (request.bookingId() != null && validReservation == null) {
      throw new RideKartUnavailableException();
    }
    var expectedStatus = validReservation == null ? KartStatus.AVAILABLE : KartStatus.RESERVED;
    if (kart.status() != expectedStatus
        || (validReservation == null
            && (!activeBookings.isEmpty()
                || !reservationLifecycleService.unexpiredAtOtherHubs(
                        request.hubId(), request.kartId(), now).isEmpty()))) {
      throw new RideKartUnavailableException();
    }
    if (validReservation == null && !paymentPort.hasPaymentMethod(userId)) {
      throw new RideDepositAuthorizationException(
          "Add a payment method first.", false);
    }
    if (validReservation != null) {
      return validReservation;
    }
    if (hubRepository.reserveKart(request.hubId(), request.kartId())
        != KartReservationResult.RESERVED) {
      throw new RideKartUnavailableException();
    }
    return null;
  }

  private String declinedDepositMessage(PaymentAttemptEntity attempt) {
    var amount = BigDecimal.valueOf(attempt.getDepositAmountMinor(), 2).toPlainString();
    return "Your payment method couldn't authorize the €"
        + amount
        + " ride deposit. Check your card in Payment Settings or try another card. "
        + "No ride was started.";
  }

  public RideCompletionResponse end(UUID rideId, RideCompletionRequest request, UUID userId) {
    if (request == null || request.hubId() == null || request.hubId().isBlank()) {
      throw new RideValidationException("Destination hub is required.");
    }
    var completion = transactions.write(() -> completePhysicalRide(rideId, request, userId));
    try {
      var outcome =
          settlements.settle(
              rideId,
              userId,
              completion.ride().paymentAuthorizationId(),
              completion.fareMinor());
      return new RideCompletionResponse(
          rideId,
          request.hubId(),
          completion.endedAt(),
          RideStatus.COMPLETED.name(),
          completion.returnedStatus().name(),
          completion.fare().total(),
          outcome.message(),
          completion.fare(),
          outcome.settlement().getStatus().name(),
          outcome.settled(),
          outcome.clientSecret());
    } catch (RuntimeException settlementFailure) {
      // The kart is already physically returned and the ride is persisted. A payment outage must
      // never make the return look unsuccessful; the durable settlement stays PENDING.
      return new RideCompletionResponse(
          rideId,
          request.hubId(),
          completion.endedAt(),
          RideStatus.COMPLETED.name(),
          completion.returnedStatus().name(),
          completion.fare().total(),
          "Ride completed. Payment is pending and will be retried.",
          completion.fare(),
          "PENDING",
          false,
          null);
    }
  }

  private PhysicalCompletion completePhysicalRide(
      UUID rideId, RideCompletionRequest request, UUID userId) {
    var ride = rideRepository.lockById(rideId).orElseThrow(RideNotFoundException::new);
    if (!ride.userId().equals(userId)) {
      throw new RideAccessDeniedException();
    }
    if (ride.status() != RideStatus.ACTIVE) {
      throw new RideAlreadyCompletedException();
    }

    var kart = hubRepository.lockKartById(ride.kartId()).orElseThrow(RideCompletionException::new);
    var destinationHub =
        hubRepository.lockHub(request.hubId()).orElseThrow(UnauthorizedHubException::new);
    var telemetry =
        telemetryPort.latestFor(ride.kartId()).orElseThrow(UnauthorizedHubException::new);
    if (!request.hubId().equals(telemetry.hubId())
        || telemetry.recordedAt() == null
        || telemetry.recordedAt().isBefore(ride.startedAt())
        || telemetry.recordedAt().isAfter(clock.instant())) {
      throw new UnauthorizedHubException();
    }
    if (destinationHub.occupancy() >= destinationHub.capacity()) {
      throw new HubFullException();
    }

    var endedAt = clock.instant();
    if (endedAt.isBefore(ride.startedAt())) {
      throw new RideValidationException("Ride end time cannot precede its start time.");
    }
    var fare = calculateFare(ride, endedAt).orElse(null);
    if (fare == null) {
      // The physical return still completes; settlement resolves the missing authorization.
      fare = new RideFare(java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
          java.math.BigDecimal.ZERO);
    }
    var finalCharge = fare.total();
    var returnedStatus =
        returnedStatus(
            kart.active(),
            telemetry.batteryLevel(),
            kart.criticalFault() || telemetry.criticalFault());
    if (returnedStatus == KartStatus.AVAILABLE
        && ride.hubId().equals(destinationHub.id())
        && reservationLifecycleService.hasUnexpiredReservationAtHub(
            destinationHub.id(), ride.kartId(), endedAt)) {
      returnedStatus = KartStatus.RESERVED;
    }

    if (!telemetryPort.lockVehicle(ride.kartId())) {
      throw new VehicleLockException();
    }
    if (!hubRepository.parkKartAtHub(request.hubId(), ride.kartId(), returnedStatus)) {
      throw new RideCompletionException();
    }
    var completedRide =
        new Ride(
            ride.id(),
            ride.userId(),
            ride.hubId(),
            ride.kartId(),
            ride.startedAt(),
            endedAt,
            request.hubId(),
            finalCharge,
            ride.paymentAuthorizationId(),
            RideStatus.COMPLETED,
            fare);
    rideRepository.save(completedRide);
    return new PhysicalCompletion(completedRide, endedAt, returnedStatus, fare,
        PaymentPort.toMinorUnits(finalCharge));
  }

  private Kart findKart(String hubId, String kartId) {
    return hubRepository
        .findById(hubId)
        .flatMap(hub -> hub.karts().stream().filter(kart -> kart.id().equals(kartId)).findFirst())
        .orElseThrow(RideKartUnavailableException::new);
  }

  private Booking findValidReservation(
      List<Booking> bookings, UUID userId, UUID bookingId, Instant now) {
    return bookings.stream()
        .filter(booking -> bookingId == null || booking.id().equals(bookingId))
        .filter(booking -> booking.userId().equals(userId))
        .filter(booking -> !booking.startsAt().isAfter(now))
        .filter(booking -> booking.endsAt().isAfter(now))
        .findFirst()
        .orElse(null);
  }

  private boolean isEligibleStatus(KartStatus status) {
    return status == KartStatus.AVAILABLE || status == KartStatus.RESERVED;
  }

  private Optional<RideFare> calculateFare(Ride ride, Instant chargeTime) {
    var duration = Duration.between(ride.startedAt(), chargeTime);
    var authorizationId = ride.paymentAuthorizationId();
    if (authorizationId == null || duration.isNegative()) {
      return Optional.empty();
    }
    if (ride.id().equals(authorizationId)) {
      var overtime =
          duration.compareTo(Duration.ofMinutes(municipalRules.getMaximumRideDurationMinutes())) > 0;
      return Optional.of(fareCalculator.calculate(duration, overtime));
    }
    return reservationLifecycleService.completedReservationEnd(authorizationId, ride.userId())
        .map(
            reservationEnd ->
                fareCalculator.calculate(duration, chargeTime.isAfter(reservationEnd)));
  }

  private KartStatus returnedStatus(boolean active, int batteryLevel, boolean criticalFault) {
    if (!active) {
      return KartStatus.INACTIVE;
    }
    if (criticalFault) {
      return KartStatus.IN_MAINTENANCE;
    }
    return batteryLevel < MINIMUM_BATTERY_LEVEL
        ? KartStatus.LOW_BATTERY
        : KartStatus.AVAILABLE;
  }

  private RideReceiptResponse receipt(Ride ride) {
    return settlements
        .find(ride.id())
        .map(settlement -> RideReceiptResponse.from(ride, settlement))
        .orElseGet(() -> RideReceiptResponse.from(ride));
  }

  private RideResponse toResponse(Ride ride, String message) {
    return new RideResponse(
        ride.id(),
        ride.hubId(),
        ride.kartId(),
        ride.startedAt(),
        ride.status().name(),
        message,
        calculateFare(ride, clock.instant()).map(RideFare::total).orElse(null));
  }

  private String payloadHash(
      String hubId, String kartId, UUID bookingId, long depositAmountMinor) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      var canonical = hubId + "|" + kartId + "|" + bookingId;
      if (bookingId == null && depositAmountMinor != DepositAmount.DEFAULT_MINOR) {
        canonical += "|" + depositAmountMinor;
      }
      return HexFormat.of()
          .formatHex(
              digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private record PhysicalCompletion(
      Ride ride,
      Instant endedAt,
      KartStatus returnedStatus,
      RideFare fare,
      long fareMinor) {}
}
