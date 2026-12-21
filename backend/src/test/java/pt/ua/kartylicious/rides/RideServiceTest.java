package pt.ua.kartylicious.rides;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.bookings.Booking;
import pt.ua.kartylicious.bookings.BookingStatus;
import pt.ua.kartylicious.bookings.ReservationLifecycleService;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentPort.AuthorizationResult;
import pt.ua.kartylicious.config.MunicipalRulesProperties;
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.TelemetrySnapshot;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.hubs.port.TelemetryPort;
import pt.ua.kartylicious.payments.AuthorizationStatus;
import pt.ua.kartylicious.payments.DepositAuthorizationService;
import pt.ua.kartylicious.payments.PaymentAttemptService;
import pt.ua.kartylicious.payments.PaymentAttemptState;
import pt.ua.kartylicious.payments.PaymentAttemptType;
import pt.ua.kartylicious.payments.PaymentTransactionRunner;
import pt.ua.kartylicious.payments.SettlementService;
import pt.ua.kartylicious.payments.SettlementStatus;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentAttemptEntity;
import pt.ua.kartylicious.payments.persistence.SettlementEntity;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import pt.ua.kartylicious.rides.port.RideRepository;

@ExtendWith(MockitoExtension.class)
class RideServiceTest {
  private static final String HUB_ID = "hub-1";
  private static final String DESTINATION_HUB_ID = "hub-2";
  private static final String KART_ID = "kart-1";
  private static final UUID USER_ID = UUID.randomUUID();
  private static final UUID RIDE_ID = UUID.randomUUID();
  private static final UUID AUTHORIZATION_ID = UUID.randomUUID();
  private static final String KEY = "idem-ride-key";
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");

  @Mock private HubRepository hubRepository;
  @Mock private ReservationLifecycleService reservationLifecycleService;
  @Mock private RideRepository rideRepository;
  @Mock private UserAccountRepository userAccountRepository;
  @Mock private PaymentPort paymentPort;
  @Mock private TelemetryPort telemetryPort;
  @Mock private PaymentAttemptService attempts;
  @Mock private DepositAuthorizationService deposits;
  @Mock private SettlementService settlements;
  @Mock private PaymentTransactionRunner transactions;

  private RideService rideService;
  private MunicipalRulesProperties municipalRules;
  private PaymentAttemptEntity attempt;

  @BeforeEach
  void setUp() {
    municipalRules = new MunicipalRulesProperties();
    municipalRules.setBaseFare(new BigDecimal("2.00"));
    municipalRules.setPerMinuteRate(new BigDecimal("0.50"));
    municipalRules.setOvertimeFee(new BigDecimal("3.00"));
    municipalRules.setMaximumRideDurationMinutes(60);
    rideService =
        new RideService(
            new FareCalculator(municipalRules),
            hubRepository,
            reservationLifecycleService,
            rideRepository,
            userAccountRepository,
            paymentPort,
            telemetryPort,
            municipalRules,
            attempts,
            deposits,
            settlements,
            transactions,
            Clock.fixed(NOW, ZoneOffset.UTC));

    attempt =
        new PaymentAttemptEntity(
            UUID.randomUUID(),
            USER_ID,
            KEY,
            "payload-hash",
            PaymentAttemptType.IMMEDIATE_RIDE,
            HUB_ID,
            KART_ID,
            NOW);

    lenient().when(transactions.write(any()))
        .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
    lenient().doAnswer(invocation -> {
      ((Runnable) invocation.getArgument(0)).run();
      return null;
    }).when(transactions).writeVoid(any());
    lenient().when(attempts.findByKey(any(), any())).thenReturn(Optional.empty());
    lenient()
        .when(attempts.createOrResume(any(), any(), any(), any(), any(), any(), anyLong(), any()))
        .thenReturn(attempt);
    lenient().when(attempts.attachRide(any(), any())).thenAnswer(invocation -> {
      attempt.attachRide(invocation.getArgument(1), NOW);
      return attempt;
    });
    lenient().when(attempts.attachBooking(any(), any())).thenAnswer(invocation -> {
      attempt.attachBooking(invocation.getArgument(1), NOW);
      return attempt;
    });
    lenient().when(attempts.lock(any())).thenReturn(attempt);
    lenient().when(attempts.remember(any(), any())).thenReturn(attempt);
    lenient().when(attempts.markReservedAuthorization(any(), any())).thenAnswer(invocation -> {
      if (attempt.getState() == PaymentAttemptState.CREATED) {
        attempt.transitionTo(PaymentAttemptState.AUTHORIZATION_PENDING, NOW);
      }
      if (attempt.getState() == PaymentAttemptState.AUTHORIZATION_PENDING) {
        attempt.transitionTo(PaymentAttemptState.AUTHORIZED, NOW);
      }
      attempt.attachAuthorization(invocation.getArgument(1), NOW);
      return attempt;
    });
    lenient().when(deposits.authorize(any())).thenAnswer(invocation -> authorizedDeposit());
    lenient().when(deposits.release(any(), any())).thenReturn(true);
    lenient().when(deposits.authorizationForBooking(any())).thenReturn(Optional.empty());
    lenient().when(settlements.settle(any(), any(), any(), anyLong()))
        .thenAnswer(invocation -> settlement(
            ((Number) invocation.getArgument(3)).longValue(), true));

    lenient()
        .when(userAccountRepository.lockById(USER_ID))
        .thenReturn(
            Optional.of(
                new UserAccount(
                    USER_ID, "rider", "rider@example.com", "hash", UserRole.END_USER)));
    lenient().when(rideRepository.findActiveByUser(USER_ID)).thenReturn(List.of());
    lenient()
        .when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of());
    lenient()
        .when(hubRepository.reserveKart(HUB_ID, KART_ID))
        .thenReturn(pt.ua.kartylicious.hubs.KartReservationResult.RESERVED);
    lenient()
        .when(hubRepository.startKart(HUB_ID, KART_ID, KartStatus.RESERVED))
        .thenReturn(true);
  }

  @Test
  @Requirement("KARTY-38")
  void endsOwnedRideAtAuthorizedHubAndSettlesTheFareAtTwentyPercentBattery() {
    givenActiveRide(NOW.minusSeconds(600));
    givenReturnConditions(20, false, true, 2, List.of());

    var response =
        rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(response.status()).isEqualTo(RideStatus.COMPLETED.name());
    assertThat(response.kartStatus()).isEqualTo(KartStatus.AVAILABLE.name());
    assertThat(response.finalCharge()).isEqualByComparingTo("7.00");
    assertThat(response.paymentStatus()).isEqualTo("SETTLED");
    assertThat(response.settled()).isTrue();
    assertThat(response.endedAt()).isEqualTo(NOW);
    verify(telemetryPort).lockVehicle(KART_ID);
    verify(settlements).settle(RIDE_ID, USER_ID, RIDE_ID, 700L);
    verify(hubRepository)
        .parkKartAtHub(DESTINATION_HUB_ID, KART_ID, KartStatus.AVAILABLE);

    var savedRide = ArgumentCaptor.forClass(Ride.class);
    verify(rideRepository).save(savedRide.capture());
    assertThat(savedRide.getValue().status()).isEqualTo(RideStatus.COMPLETED);
    assertThat(savedRide.getValue().endHubId()).isEqualTo(DESTINATION_HUB_ID);
  }

  @Test
  @Requirement("KARTY-38")
  void endsRideAsLowBatteryAtNineteenPercent() {
    givenActiveRide(NOW.minusSeconds(600));
    givenReturnConditions(19, false, true, 2, List.of());

    var response =
        rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(response.kartStatus()).isEqualTo(KartStatus.LOW_BATTERY.name());
    verify(hubRepository)
        .parkKartAtHub(DESTINATION_HUB_ID, KART_ID, KartStatus.LOW_BATTERY);
  }

  @Test
  @Requirement("KARTY-38")
  void appliesConfiguredOvertimeFeeAfterMaximumRideDuration() {
    givenActiveRide(NOW.minusSeconds(61 * 60));
    givenReturnConditions(80, false, true, 2, List.of());

    var response =
        rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(response.finalCharge()).isEqualByComparingTo("35.50");
    verify(settlements).settle(RIDE_ID, USER_ID, RIDE_ID, 3550L);
  }

  @Requirement("KARTY-43")
  @ParameterizedTest
  @CsvSource({"3599, 0.00", "3600, 0.00", "3601, 3.00"})
  void immediateRideOvertimeStartsAfterTheMunicipalLimit(long elapsedSeconds, String overtimeFee) {
    givenActiveRide(NOW.minusSeconds(elapsedSeconds), RIDE_ID);
    givenReturnConditions(80, false, true, 2, List.of());

    var completion = rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(completion.fare().overtimeFee()).isEqualByComparingTo(overtimeFee);
    assertThat(completion.finalCharge()).isEqualByComparingTo(completion.fare().total());
    verify(settlements)
        .settle(RIDE_ID, USER_ID, RIDE_ID, PaymentPort.toMinorUnits(completion.finalCharge()));
  }

  @Requirement("KARTY-43")
  @ParameterizedTest
  @CsvSource({"600, 1, 0.00", "600, 0, 0.00", "600, -1, 3.00", "3900, 1, 0.00"})
  void reservedRideOvertimeStartsAfterTheReservedEnd(
      long elapsedSeconds, long secondsUntilReservedEnd, String overtimeFee) {
    givenActiveRide(NOW.minusSeconds(elapsedSeconds), AUTHORIZATION_ID);
    givenReturnConditions(80, false, true, 2, List.of());
    when(reservationLifecycleService.completedReservationEnd(AUTHORIZATION_ID, USER_ID))
        .thenReturn(Optional.of(NOW.plusSeconds(secondsUntilReservedEnd)));

    var completion = rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(completion.fare().overtimeFee()).isEqualByComparingTo(overtimeFee);
    assertThat(completion.finalCharge()).isEqualByComparingTo(completion.fare().total());
    verify(settlements)
        .settle(
            RIDE_ID,
            USER_ID,
            AUTHORIZATION_ID,
            PaymentPort.toMinorUnits(completion.finalCharge()));
  }

  @Requirement("KARTY-43")
  @Test
  void missingReservationAuthorizationStillCompletesThePhysicalReturn() {
    givenActiveRide(NOW.minusSeconds(600), null);
    givenReturnConditions(80, false, true, 2, List.of());
    when(settlements.settle(any(), any(), any(), anyLong()))
        .thenReturn(new SettlementService.SettlementOutcome(
            failedSettlement(RIDE_ID, 0L, SettlementStatus.FAILED),
            false,
            "Payment pending: no authorization was found.",
            null));

    var response =
        rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(response.status()).isEqualTo(RideStatus.COMPLETED.name());
    assertThat(response.finalCharge()).isEqualByComparingTo("0.00");
    assertThat(response.settled()).isFalse();
    assertThat(response.paymentStatus()).isEqualTo("FAILED");
    assertThat(response.message()).isEqualTo("Payment pending: no authorization was found.");
    verify(settlements).settle(RIDE_ID, USER_ID, null, 0L);
    verify(telemetryPort).lockVehicle(KART_ID);
    verify(hubRepository).parkKartAtHub(DESTINATION_HUB_ID, KART_ID, KartStatus.AVAILABLE);
  }

  @Requirement("KARTY-41")
  @Test
  void activeRideEstimateUsesTheReservationCutoffAndCurrentDuration() {
    var ride = new Ride(
        RIDE_ID, USER_ID, HUB_ID, KART_ID, NOW.minusSeconds(600), null, null, null,
        AUTHORIZATION_ID, RideStatus.ACTIVE);
    when(rideRepository.findActiveByUser(USER_ID)).thenReturn(List.of(ride));
    when(reservationLifecycleService.completedReservationEnd(AUTHORIZATION_ID, USER_ID))
        .thenReturn(Optional.of(NOW.minusSeconds(1)));

    var response = rideService.activeRide(USER_ID).orElseThrow();

    assertThat(response.estimatedCharge()).isEqualByComparingTo("10.00");
    verify(settlements, never()).settle(any(), any(), any(), anyLong());
  }

  @Requirement("KARTY-43")
  @Test
  void itemizedFarePreservesTotalRoundingWithFractionalCentRates() {
    municipalRules.setBaseFare(new BigDecimal("0.004"));
    municipalRules.setPerMinuteRate(new BigDecimal("0.0001"));
    municipalRules.setOvertimeFee(new BigDecimal("0.005"));
    givenActiveRide(NOW.minusSeconds(61 * 60), RIDE_ID);
    givenReturnConditions(80, false, true, 2, List.of());

    var completion = rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(completion.fare())
        .isEqualTo(new RideFare(new BigDecimal("0.00"), new BigDecimal("0.01"),
            new BigDecimal("0.01")));
    assertThat(completion.finalCharge()).isEqualByComparingTo("0.02");
    verify(settlements).settle(RIDE_ID, USER_ID, RIDE_ID, 2L);
  }

  @Test
  @Requirement("KARTY-38")
  void rejectsEndWhenLatestTelemetryIsOutsideSelectedHub() {
    givenActiveRide(NOW.minusSeconds(600));
    givenReturnConditions(80, false, true, 2, List.of());
    when(telemetryPort.latestFor(KART_ID))
        .thenReturn(
            Optional.of(new TelemetrySnapshot(KART_ID, HUB_ID, 80, false, NOW)));

    assertThatThrownBy(
            () ->
                rideService.end(
                    RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID))
        .isInstanceOf(UnauthorizedHubException.class)
        .hasMessage("Park at an authorized hub");

    verify(settlements, never()).settle(any(), any(), any(), anyLong());
    verify(rideRepository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-38")
  void rejectsTelemetryRecordedBeforeTheRideStarted() {
    var startedAt = NOW.minusSeconds(600);
    givenActiveRide(startedAt);
    givenReturnConditions(80, false, true, 2, List.of());
    when(telemetryPort.latestFor(KART_ID))
        .thenReturn(
            Optional.of(
                new TelemetrySnapshot(
                    KART_ID,
                    DESTINATION_HUB_ID,
                    80,
                    false,
                    startedAt.minusSeconds(1))));

    assertThatThrownBy(
            () ->
                rideService.end(
                    RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID))
        .isInstanceOf(UnauthorizedHubException.class)
        .hasMessage("Park at an authorized hub");

    verify(telemetryPort, never()).lockVehicle(any());
    verify(settlements, never()).settle(any(), any(), any(), anyLong());
  }

  @Test
  @Requirement("KARTY-38")
  void rejectsEndWhenDestinationHubIsFull() {
    givenActiveRide(NOW.minusSeconds(600));
    var parkedKart =
        new Kart("parked", "Parked kart", 80, KartStatus.AVAILABLE, true, false);
    givenReturnConditions(80, false, true, 1, List.of(parkedKart));

    assertThatThrownBy(
            () ->
                rideService.end(
                    RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID))
        .isInstanceOf(HubFullException.class)
        .hasMessage("The hub is full");

    verify(telemetryPort, never()).lockVehicle(any());
    verify(settlements, never()).settle(any(), any(), any(), anyLong());
  }

  @Test
  @Requirement("KARTY-38")
  void rejectsEndByAnotherEndUser() {
    givenActiveRide(NOW.minusSeconds(600));

    assertThatThrownBy(
            () ->
                rideService.end(
                    RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), UUID.randomUUID()))
        .isInstanceOf(RideAccessDeniedException.class);

    verify(hubRepository, never()).lockHub(any());
    verify(settlements, never()).settle(any(), any(), any(), anyLong());
  }

  @Test
  @Requirement("KARTY-38")
  void duplicateCompletionDoesNotChargeAgain() {
    var completedRide =
        completedRide(NOW.minusSeconds(600), NOW.minusSeconds(60), new BigDecimal("7.00"));
    when(rideRepository.lockById(RIDE_ID)).thenReturn(Optional.of(completedRide));

    assertThatThrownBy(
            () ->
                rideService.end(
                    RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID))
        .isInstanceOf(RideAlreadyCompletedException.class);

    verify(settlements, never()).settle(any(), any(), any(), anyLong());
  }

  @Test
  @Requirement("KARTY-38")
  void paymentFailureDoesNotBlockThePhysicalReturn() {
    givenActiveRide(NOW.minusSeconds(600));
    givenReturnConditions(80, false, true, 2, List.of());
    when(settlements.settle(any(), any(), any(), anyLong()))
        .thenReturn(new SettlementService.SettlementOutcome(
            failedSettlement(RIDE_ID, 700L, SettlementStatus.PENDING),
            false,
            "Ride completed. The remaining fare is still pending.",
            null));

    var response =
        rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(response.status()).isEqualTo(RideStatus.COMPLETED.name());
    assertThat(response.settled()).isFalse();
    assertThat(response.paymentStatus()).isEqualTo("PENDING");
    assertThat(response.message()).isEqualTo("Ride completed. The remaining fare is still pending.");
    verify(hubRepository).parkKartAtHub(DESTINATION_HUB_ID, KART_ID, KartStatus.AVAILABLE);
    verify(rideRepository).save(any(Ride.class));
  }

  @Test
  @Requirement("KARTY-38")
  void lockFailureDoesNotChargeOrCompleteTheRide() {
    givenActiveRide(NOW.minusSeconds(600));
    givenReturnConditions(80, false, true, 2, List.of());
    when(telemetryPort.lockVehicle(KART_ID)).thenReturn(false);

    assertThatThrownBy(
            () ->
                rideService.end(
                    RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID))
        .isInstanceOf(VehicleLockException.class);

    verify(settlements, never()).settle(any(), any(), any(), anyLong());
    verify(hubRepository, never()).parkKartAtHub(any(), any(), any());
    verify(rideRepository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-38")
  void criticalFaultReturnsKartToMaintenance() {
    givenActiveRide(NOW.minusSeconds(600));
    givenReturnConditions(80, true, true, 2, List.of());

    var response =
        rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(response.kartStatus()).isEqualTo(KartStatus.IN_MAINTENANCE.name());
    verify(hubRepository)
        .parkKartAtHub(DESTINATION_HUB_ID, KART_ID, KartStatus.IN_MAINTENANCE);
  }

  @Test
  @Requirement("KARTY-39")
  void cleanTelemetryCannotClearAReportedCriticalFaultOnReturn() {
    givenActiveRide(NOW.minusSeconds(600));
    givenReturnConditions(80, false, true, 2, List.of());
    when(hubRepository.lockKartById(KART_ID))
        .thenReturn(
            Optional.of(new Kart(KART_ID, "Kart 1", 80, KartStatus.IN_USE, true, true)));

    var response =
        rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(response.kartStatus()).isEqualTo(KartStatus.IN_MAINTENANCE.name());
    verify(hubRepository).parkKartAtHub(DESTINATION_HUB_ID, KART_ID, KartStatus.IN_MAINTENANCE);
  }

  @Test
  @Requirement("KARTY-38")
  void inactiveKartRemainsInactiveAfterReturn() {
    givenActiveRide(NOW.minusSeconds(600));
    givenReturnConditions(80, false, false, 2, List.of());

    var response =
        rideService.end(RIDE_ID, new RideCompletionRequest(DESTINATION_HUB_ID), USER_ID);

    assertThat(response.kartStatus()).isEqualTo(KartStatus.INACTIVE.name());
    verify(hubRepository)
        .parkKartAtHub(DESTINATION_HUB_ID, KART_ID, KartStatus.INACTIVE);
  }

  @Test
  @Requirement("KARTY-37")
  void startsAnAvailableRideAndStartsTheTripTimer() {
    when(paymentPort.hasPaymentMethod(USER_ID)).thenReturn(true);
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false));

    var response = rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY);

    assertThat(response.status()).isEqualTo(RideStatus.ACTIVE.name());
    assertThat(response.message()).isEqualTo("Ride started.");
    assertThat(response.startedAt()).isNotNull();
    verify(hubRepository).reserveKart(HUB_ID, KART_ID);
    verify(hubRepository).startKart(HUB_ID, KART_ID, KartStatus.RESERVED);
    verify(deposits).authorize(attempt.getId());
    verify(rideRepository).save(any(Ride.class));
    verify(telemetryPort).rideStarted(KART_ID);
  }

  @Test
  @Requirement("KARTY-37")
  void startsAReservedRideOnlyForTheUserWhoReservedIt() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.RESERVED, true, false));
    var booking = activeBooking(USER_ID);
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of(booking));
    var authorization = reservedAuthorization(booking.id(), AuthorizationStatus.AUTHORIZED,
        NOW.plusSeconds(3600));
    when(deposits.authorizationForBooking(booking.id())).thenReturn(Optional.of(authorization));

    rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY);

    verify(hubRepository).startKart(HUB_ID, KART_ID, KartStatus.RESERVED);
    verify(reservationLifecycleService).completeById(booking.id());
    verify(deposits, never()).authorize(any());
    var savedRide = ArgumentCaptor.forClass(Ride.class);
    verify(rideRepository).save(savedRide.capture());
    assertThat(savedRide.getValue().paymentAuthorizationId()).isEqualTo(booking.id());
  }

  @Test
  @Requirement("KARTY-37")
  void startsAReservedRideAtTheExactReservationStartBoundary() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.RESERVED, true, false));
    var booking =
        new Booking(
            UUID.randomUUID(),
            USER_ID,
            HUB_ID,
            KART_ID,
            NOW,
            NOW.plusSeconds(600),
            BookingStatus.ACTIVE);
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of(booking));
    when(deposits.authorizationForBooking(booking.id()))
        .thenReturn(Optional.of(reservedAuthorization(
            booking.id(), AuthorizationStatus.AUTHORIZED, NOW.plusSeconds(3600))));

    rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY);

    verify(hubRepository).startKart(HUB_ID, KART_ID, KartStatus.RESERVED);
    verify(reservationLifecycleService).completeById(booking.id());
  }

  @Test
  @Requirement("KARTY-37")
  void rejectsAReservedRideOwnedByAnotherUser() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.RESERVED, true, false));
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of(activeBooking(UUID.randomUUID())));

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY))
        .isInstanceOf(RideKartUnavailableException.class);
    verify(hubRepository, never()).startKart(any(), any(), any());
  }

  @Test
  @Requirement("KARTY-37")
  void rejectsNineteenPercentAndFlagsTheKartAsLowBattery() {
    givenKart(new Kart(KART_ID, "Kart 1", 19, KartStatus.AVAILABLE, true, false));

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY))
        .isInstanceOf(LowBatteryException.class)
        .hasMessage("Kart has low battery.");
    verify(hubRepository).markKartLowBattery(HUB_ID, KART_ID);
    verify(rideRepository, never()).save(any(Ride.class));
  }

  @Test
  @Requirement("KARTY-37")
  void acceptsExactlyTwentyPercentBattery() {
    when(paymentPort.hasPaymentMethod(USER_ID)).thenReturn(true);
    givenKart(new Kart(KART_ID, "Kart 1", 20, KartStatus.AVAILABLE, true, false));

    rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY);

    verify(rideRepository).save(any(Ride.class));
  }

  @Test
  @Requirement("KARTY-37")
  void rejectsASecondActiveRide() {
    when(rideRepository.findActiveByUser(USER_ID))
        .thenReturn(
            List.of(
                new Ride(
                    UUID.randomUUID(),
                    USER_ID,
                    HUB_ID,
                    "kart-0",
                    NOW,
                    RideStatus.ACTIVE)));

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY))
        .isInstanceOf(ActiveRideException.class)
        .hasMessage("Only one active trip is allowed per user.");
    verify(hubRepository, never()).startKart(any(), any(), any());
  }

  @Test
  @Requirement("KARTY-37")
  void rejectsARideWhenTheLockedUserAccountIsInactive() {
    when(userAccountRepository.lockById(USER_ID))
        .thenReturn(
            Optional.of(
                new UserAccount(
                    USER_ID,
                    "rider",
                    "rider@example.com",
                    "hash",
                    UserRole.END_USER,
                    false)));

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY))
        .isInstanceOf(RideValidationException.class)
        .hasMessage("User account is inactive.");

    verify(hubRepository, never()).startKart(any(), any(), any());
  }

  @Test
  @Requirement("KARTY-37")
  void rejectsAReservedRideBeforeItsReservationWindow() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.RESERVED, true, false));
    var futureBooking =
        new Booking(
            UUID.randomUUID(),
            USER_ID,
            HUB_ID,
            KART_ID,
            NOW.plusSeconds(60),
            NOW.plusSeconds(600),
            BookingStatus.ACTIVE);
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of(futureBooking));

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY))
        .isInstanceOf(RideKartUnavailableException.class);

    verify(hubRepository, never()).startKart(any(), any(), any());
  }

  @Test
  @Requirement({"KARTY-37", "KARTY-43"})
  void rejectsAnImmediateRideWhenDepositAuthorizationIsDeclined() {
    attempt =
        new PaymentAttemptEntity(
            UUID.randomUUID(),
            USER_ID,
            KEY,
            "payload-hash",
            PaymentAttemptType.IMMEDIATE_RIDE,
            HUB_ID,
            KART_ID,
            500L,
            NOW);
    when(paymentPort.hasPaymentMethod(USER_ID)).thenReturn(true);
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false));
    when(deposits.authorize(any()))
        .thenReturn(new DepositAuthorizationService.DepositOutcome(
            authorization(AuthorizationStatus.FAILED),
            AuthorizationResult.declined(null, "declined")));

    assertThatThrownBy(
            () ->
                rideService.start(
                    new RideRequest(HUB_ID, KART_ID, null, new BigDecimal("5.00")),
                    USER_ID,
                    KEY))
        .isInstanceOf(RideDepositAuthorizationException.class)
        .hasMessage(
            "Your payment method couldn't authorize the €5.00 ride deposit. "
                + "Check your card in Payment Settings or try another card. No ride was started.");

    verify(rideRepository, never()).save(any());
  }

  @Test
  @Requirement({"KARTY-37", "KARTY-43"})
  void rejectsAnImmediateRideWhenDepositAuthorizationNeedsCustomerAction() {
    when(paymentPort.hasPaymentMethod(USER_ID)).thenReturn(true);
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false));
    when(deposits.authorize(any()))
        .thenReturn(new DepositAuthorizationService.DepositOutcome(
            authorization(AuthorizationStatus.REQUIRES_ACTION),
            AuthorizationResult.requiresAction("sim_pi_1", "requires_action", "secret")));

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY))
        .isInstanceOfSatisfying(
            RideDepositAuthorizationException.class,
            exception -> {
              assertThat(exception)
                  .hasMessage("Payment authentication is required before the ride can start.");
              assertThat(exception.requiresCustomerAction()).isTrue();
              assertThat(exception.clientSecret()).isEqualTo("secret");
            });

    verify(rideRepository, never()).save(any());
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void rejectsImmediateRideWithoutPaymentMethodBeforeStartingKart() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false));
    when(paymentPort.hasPaymentMethod(USER_ID)).thenReturn(false);

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY))
        .isInstanceOf(RideDepositAuthorizationException.class)
        .hasMessage("Add a payment method first.");

    verify(hubRepository, never()).reserveKart(any(), any());
    verify(hubRepository, never()).startKart(any(), any(), any());
    verify(deposits, never()).authorize(any());
    verify(rideRepository, never()).save(any());
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void startsReservedRideWithExistingHoldWithoutCurrentPaymentMethod() {
    var booking =
        new Booking(
            AUTHORIZATION_ID,
            USER_ID,
            HUB_ID,
            KART_ID,
            NOW.minusSeconds(60),
            NOW.plusSeconds(600),
            BookingStatus.ACTIVE);
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of(booking));
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.RESERVED, true, false));
    var authorization =
        reservedAuthorization(booking.id(), AuthorizationStatus.AUTHORIZED, NOW.plusSeconds(3600));
    when(deposits.authorizationForBooking(booking.id())).thenReturn(Optional.of(authorization));

    var response =
        rideService.start(new RideRequest(HUB_ID, KART_ID, AUTHORIZATION_ID), USER_ID, KEY);

    assertThat(response.status()).isEqualTo(RideStatus.ACTIVE.name());
    verify(deposits).authorizationForBooking(booking.id());
    verify(deposits, never()).authorize(any());
    verify(paymentPort, never()).hasPaymentMethod(USER_ID);
    verify(rideRepository).save(any(Ride.class));
  }

  @Test
  @Requirement("KARTY-37")
  void rejectsReservedRideWhenTheReservationAuthorizationIsMissing() {
    var booking = activeBooking(USER_ID);
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of(booking));
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.RESERVED, true, false));
    when(deposits.authorizationForBooking(booking.id())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> rideService.start(
        new RideRequest(HUB_ID, KART_ID, booking.id()), USER_ID, KEY))
        .isInstanceOf(RideDepositAuthorizationException.class)
        .hasMessage("This reservation's deposit authorization needs renewal before the ride can start.");

    verify(attempts).remember(
        attempt.getId(),
        "Reservation authorization is unavailable or expired; renewal is required.");
    verify(rideRepository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-37")
  void rejectsReservedRideWhenTheReservationAuthorizationExpired() {
    var booking = activeBooking(USER_ID);
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of(booking));
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.RESERVED, true, false));
    when(deposits.authorizationForBooking(booking.id()))
        .thenReturn(Optional.of(reservedAuthorization(
            booking.id(), AuthorizationStatus.AUTHORIZED, NOW.minusSeconds(1))));

    assertThatThrownBy(() -> rideService.start(
        new RideRequest(HUB_ID, KART_ID, booking.id()), USER_ID, KEY))
        .isInstanceOf(RideDepositAuthorizationException.class)
        .hasMessage("This reservation's deposit authorization needs renewal before the ride can start.");

    verify(rideRepository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-37")
  void rejectsAStartWithoutAnIdempotencyKey() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false));

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, " "))
        .isInstanceOf(RideValidationException.class)
        .hasMessage("An Idempotency-Key header is required.");

    verify(rideRepository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-37")
  void propagatesImmediateRidePersistenceFailureToRollBackTheDeposit() {
    when(paymentPort.hasPaymentMethod(USER_ID)).thenReturn(true);
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false));
    doThrow(new IllegalStateException("database unavailable"))
        .when(rideRepository)
        .save(any(Ride.class));

    assertThatThrownBy(() -> rideService.start(new RideRequest(HUB_ID, KART_ID), USER_ID, KEY))
        .isInstanceOf(IllegalStateException.class);

    var capture = ArgumentCaptor.forClass(UUID.class);
    verify(deposits).release(any(), capture.capture());
    assertThat(capture.getValue()).isNotNull();
  }

  private DepositAuthorizationService.DepositOutcome authorizedDeposit() {
    if (attempt.getState() == PaymentAttemptState.CREATED) {
      attempt.transitionTo(PaymentAttemptState.AUTHORIZATION_PENDING, NOW);
    }
    if (attempt.getState() == PaymentAttemptState.AUTHORIZATION_PENDING) {
      attempt.transitionTo(PaymentAttemptState.AUTHORIZED, NOW);
    }
    var authorization = authorization(AuthorizationStatus.AUTHORIZED);
    attempt.attachAuthorization(authorization.getId(), NOW);
    return new DepositAuthorizationService.DepositOutcome(
        authorization,
        AuthorizationResult.authorized("sim_pi_1", "requires_capture", NOW.plusSeconds(3600)));
  }

  private AuthorizationEntity authorization(AuthorizationStatus status) {
    return new AuthorizationEntity(
        UUID.randomUUID(),
        attempt.getId(),
        USER_ID,
        attempt.getBookingId(),
        null,
        1,
        2000,
        "eur",
        "simulated",
        "sim_pi_1",
        "requires_capture",
        status,
        NOW.plusSeconds(7 * 24 * 3600),
        NOW);
  }

  private AuthorizationEntity reservedAuthorization(
      UUID bookingId, AuthorizationStatus status, Instant captureBefore) {
    return new AuthorizationEntity(
        UUID.randomUUID(),
        attempt.getId(),
        USER_ID,
        bookingId,
        null,
        1,
        2000,
        "eur",
        "simulated",
        "sim_pi_reserved",
        "requires_capture",
        status,
        captureBefore,
        NOW);
  }

  private SettlementService.SettlementOutcome settlement(long fareMinor, boolean settled) {
    var settlement =
        new SettlementEntity(RIDE_ID, USER_ID, AUTHORIZATION_ID, fareMinor, "eur", NOW);
    if (settled) {
      settlement.recordDepositCapture(fareMinor, "succeeded", NOW);
      settlement.recordReleased(0, java.time.Instant.now());
    }
    return new SettlementService.SettlementOutcome(
        settlement, settled, settled ? "Payment settled." : "Payment pending.", null);
  }

  private SettlementEntity failedSettlement(
      UUID rideId, long fareMinor, SettlementStatus status) {
    var settlement =
        new SettlementEntity(rideId, USER_ID, AUTHORIZATION_ID, fareMinor, "eur", NOW);
    settlement.recordFailure(status, "declined", NOW);
    return settlement;
  }

  private void givenKart(Kart kart) {
    lenient()
        .when(hubRepository.findById(HUB_ID))
        .thenReturn(
            Optional.of(new Hub(HUB_ID, "Central Hub", "Main Street", 10, List.of(kart))));
  }

  private void givenActiveRide(Instant startedAt) {
    givenActiveRide(startedAt, RIDE_ID);
  }

  private void givenActiveRide(Instant startedAt, UUID authorizationId) {
    when(rideRepository.lockById(RIDE_ID))
        .thenReturn(
            Optional.of(
                new Ride(
                    RIDE_ID,
                    USER_ID,
                    HUB_ID,
                    KART_ID,
                    startedAt,
                    null,
                    null,
                    null,
                    authorizationId,
                    RideStatus.ACTIVE)));
  }

  private Ride completedRide(Instant startedAt, Instant endedAt, BigDecimal finalCharge) {
    return new Ride(
        RIDE_ID,
        USER_ID,
        HUB_ID,
        KART_ID,
        startedAt,
        endedAt,
        DESTINATION_HUB_ID,
        finalCharge,
        AUTHORIZATION_ID,
        RideStatus.COMPLETED);
  }

  private void givenReturnConditions(
      int batteryLevel,
      boolean criticalFault,
      boolean active,
      int capacity,
      List<Kart> parkedKarts) {
    when(hubRepository.lockHub(DESTINATION_HUB_ID))
        .thenReturn(
            Optional.of(
                new Hub(
                    DESTINATION_HUB_ID,
                    "Destination Hub",
                    "Destination Street",
                    capacity,
                    parkedKarts)));
    when(hubRepository.lockKartById(KART_ID))
        .thenReturn(
            Optional.of(
                new Kart(
                    KART_ID,
                    "Kart 1",
                    batteryLevel,
                    KartStatus.IN_USE,
                    active,
                    criticalFault)));
    when(telemetryPort.latestFor(KART_ID))
        .thenReturn(
            Optional.of(
                new TelemetrySnapshot(
                    KART_ID, DESTINATION_HUB_ID, batteryLevel, criticalFault, NOW)));
    lenient().when(telemetryPort.lockVehicle(KART_ID)).thenReturn(true);
    lenient().when(hubRepository.parkKartAtHub(any(), any(), any())).thenReturn(true);
  }

  private Booking activeBooking(UUID userId) {
    return new Booking(
        UUID.randomUUID(),
        userId,
        HUB_ID,
        KART_ID,
        NOW.minusSeconds(60),
        NOW.plusSeconds(600),
        BookingStatus.ACTIVE);
  }
}
