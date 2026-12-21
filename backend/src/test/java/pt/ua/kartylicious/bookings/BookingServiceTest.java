package pt.ua.kartylicious.bookings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.bookings.port.BookingRepository;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentPort.AuthorizationResult;
import pt.ua.kartylicious.config.MunicipalRulesProperties;
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartReservationResult;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.municipal.MunicipalRulesService;
import pt.ua.kartylicious.payments.AuthorizationStatus;
import pt.ua.kartylicious.payments.DepositAuthorizationService;
import pt.ua.kartylicious.payments.PaymentAttemptService;
import pt.ua.kartylicious.payments.PaymentAttemptState;
import pt.ua.kartylicious.payments.PaymentAttemptType;
import pt.ua.kartylicious.payments.PaymentTransactionRunner;
import pt.ua.kartylicious.payments.persistence.AuthorizationEntity;
import pt.ua.kartylicious.payments.persistence.PaymentAttemptEntity;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import pt.ua.kartylicious.rides.FareCalculator;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

  private static final String HUB_ID = "hub-1";
  private static final String KART_ID = "kart-1";
  private static final UUID FIRST_USER = UUID.randomUUID();
  private static final UUID SECOND_USER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");
  private static final String KEY = "idem-booking-key";

  @Mock private HubRepository hubRepository;
  @Mock private BookingRepository bookingRepository;
  @Mock private PaymentPort paymentPort;
  @Mock private UserAccountRepository userAccountRepository;
  @Mock private ReservationLifecycleService reservationLifecycleService;
  @Mock private MunicipalRulesService municipalRulesService;
  @Mock private PaymentAttemptService attempts;
  @Mock private DepositAuthorizationService deposits;
  @Mock private PaymentTransactionRunner transactions;

  private MunicipalRulesProperties municipalRules;
  private BookingService bookingService;
  private PaymentAttemptEntity attempt;

  @BeforeEach
  void setUp() {
    municipalRules = new MunicipalRulesProperties();
    lenient().when(municipalRulesService.maximumReservationDurationMinutes()).thenReturn(60L);
    bookingService =
        new BookingService(
            new FareCalculator(municipalRules),
            hubRepository,
            bookingRepository,
            userAccountRepository,
            reservationLifecycleService,
            municipalRulesService,
            attempts,
            deposits,
            paymentPort,
            transactions,
            Clock.fixed(NOW, ZoneOffset.UTC));

    attempt =
        new PaymentAttemptEntity(
            UUID.randomUUID(), FIRST_USER, KEY, "hash", PaymentAttemptType.BOOKING, HUB_ID,
            KART_ID, NOW);
    attempt.attachBooking(UUID.randomUUID(), NOW);

    lenient().when(transactions.write(any()))
        .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
    lenient().doAnswer(invocation -> {
      ((Runnable) invocation.getArgument(0)).run();
      return null;
    }).when(transactions).writeVoid(any());
    lenient().when(attempts.findByKey(any(), any())).thenReturn(Optional.empty());
    lenient()
        .when(attempts.createOrResume(any(), any(), any(), any(), any(), any(), anyLong(), any()))
        .thenAnswer(
            invocation -> {
              attempt =
                  new PaymentAttemptEntity(
                      invocation.getArgument(7),
                      invocation.getArgument(0),
                      invocation.getArgument(1),
                      invocation.getArgument(2),
                      invocation.getArgument(3),
                      invocation.getArgument(4),
                      invocation.getArgument(5),
                      invocation.getArgument(6),
                      NOW);
              return attempt;
            });
    lenient()
        .when(attempts.attachBooking(any(), any()))
        .thenAnswer(
            invocation -> {
              attempt.attachBooking(invocation.getArgument(1), NOW);
              return attempt;
            });
    lenient().when(attempts.lock(any())).thenAnswer(invocation -> attempt);
    lenient()
        .when(attempts.attachAuthorization(any(), any()))
        .thenAnswer(
            invocation -> {
              attempt.attachAuthorization(invocation.getArgument(1), NOW);
              return attempt;
            });
    lenient().when(deposits.authorize(any())).thenAnswer(invocation -> authorizedDeposit());
    lenient().when(bookingRepository.save(any(Booking.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    lenient().when(paymentPort.hasPaymentMethod(any())).thenReturn(true);

    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, false));
    lenient().when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID)).thenReturn(List.of());
    lenient().when(hubRepository.reserveKart(HUB_ID, KART_ID))
        .thenReturn(KartReservationResult.RESERVED);
    lenient().when(userAccountRepository.lockById(any()))
        .thenAnswer(invocation -> Optional.of(user(invocation.getArgument(0), true)));
  }

  @Requirement("KARTY-36")
  @Test
  void booksAnAvailableKartAndAddsItToTheUserActiveTrips() {
    var response = bookingService.book(requestAt(10, 20), FIRST_USER, KEY);

    assertThat(response.status()).isEqualTo(BookingStatus.ACTIVE.name());
    assertThat(response.message()).isEqualTo("Booking confirmed.");
    verify(deposits).authorize(attempt.getId());
    verify(hubRepository, org.mockito.Mockito.atLeastOnce()).reserveKart(HUB_ID, KART_ID);
    verify(bookingRepository).save(any(Booking.class));
  }

  @Requirement({"KARTY-42", "BR7"})
  @Test
  void rejectsBookingWithoutPaymentMethodBeforeReservingKart() {
    when(paymentPort.hasPaymentMethod(FIRST_USER)).thenReturn(false);

    assertThatThrownBy(() -> bookingService.book(requestAt(10, 20), FIRST_USER, KEY))
        .isInstanceOf(DepositAuthorizationException.class)
        .hasMessage("Add a payment method first.");

    verify(hubRepository, never()).reserveKart(HUB_ID, KART_ID);
    verify(deposits, never()).authorize(any());
    verify(bookingRepository, never()).save(any(Booking.class));
  }

  @Requirement({"KARTY-42", "BR7"})
  @Test
  void declinedAuthorizationLeavesNoConfirmedBookingAndReleasesTheClaim() {
    when(deposits.authorize(any()))
        .thenAnswer(
            invocation ->
                new DepositAuthorizationService.DepositOutcome(
                    authorization(), AuthorizationResult.declined(null, "declined")));

    assertThatThrownBy(() -> bookingService.book(requestAt(10, 20), FIRST_USER, KEY))
        .isInstanceOf(DepositAuthorizationException.class);

    verify(bookingRepository, never()).save(any(Booking.class));
    verify(hubRepository)
        .reconcileReservedKart(KART_ID, false);
  }

  @Requirement("KARTY-36")
  @Test
  void acceptsTheMinimumBatteryBoundary() {
    givenKart(new Kart(KART_ID, "Kart 1", 20, KartStatus.AVAILABLE, true, false));

    bookingService.book(requestAt(10, 20), FIRST_USER, KEY);

    verify(bookingRepository).save(any(Booking.class));
  }

  @Requirement({"KARTY-36", "KARTY-44"})
  @Test
  void rejectsAReservationLongerThanTheMaximumDuration() {
    assertThatThrownBy(() -> bookingService.book(requestAt(10, 71), FIRST_USER, KEY))
        .isInstanceOf(BookingValidationException.class)
        .hasMessage("Maximum permitted rental duration: 60 minutes");

    verify(bookingRepository, never()).save(any(Booking.class));
    verify(hubRepository, never()).reserveKart(HUB_ID, KART_ID);
  }

  @Requirement("KARTY-36")
  @Test
  void acceptsTheMaximumDurationBoundary() {
    bookingService.book(requestAt(10, 70), FIRST_USER, KEY);

    verify(bookingRepository).save(any(Booking.class));
  }

  @Requirement("KARTY-36")
  @Test
  void rejectsANegativeDuration() {
    assertThatThrownBy(() -> bookingService.book(requestAt(10, 9), FIRST_USER, KEY))
        .isInstanceOf(BookingValidationException.class)
        .hasMessage("Booking duration must be positive.");

    verify(bookingRepository, never()).save(any(Booking.class));
  }

  @Requirement("KARTY-36")
  @Test
  void preventsDoubleBookingWhenTheKartIsReservedBeforeTheSecondRequest() {
    var savedBookings = new ArrayList<Booking>();
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenAnswer(invocation -> savedBookings);
    when(bookingRepository.save(any(Booking.class)))
        .thenAnswer(
            invocation -> {
              var booking = invocation.getArgument(0, Booking.class);
              savedBookings.add(booking);
              return booking;
            });
    when(hubRepository.reserveKart(HUB_ID, KART_ID))
        .thenReturn(
            KartReservationResult.RESERVED,
            KartReservationResult.RESERVED,
            KartReservationResult.IN_USE);

    bookingService.book(requestAt(10, 20), FIRST_USER, "first-key");

    assertThatThrownBy(() -> bookingService.book(requestAt(15, 25), SECOND_USER, "second-key"))
        .isInstanceOfSatisfying(
            KartUnavailableException.class,
            exception -> {
              assertThat(exception).hasMessage("The kart is no longer available.");
              assertThat(exception.expectedContention()).isTrue();
            });

    assertThat(savedBookings).hasSize(1);
  }

  @Requirement({"KARTY-47", "BR12"})
  @Test
  void marksAnInUseReservationRaceAsExpectedContention() {
    when(hubRepository.reserveKart(HUB_ID, KART_ID)).thenReturn(KartReservationResult.IN_USE);

    assertThatThrownBy(() -> bookingService.book(requestAt(10, 20), FIRST_USER, KEY))
        .isInstanceOfSatisfying(
            KartUnavailableException.class,
            exception -> assertThat(exception.expectedContention()).isTrue());
  }

  @Requirement("KARTY-36")
  @Test
  void allowsConsecutiveBookingsWhenTheNextStartsAtThePreviousEnd() {
    var savedBookings = new ArrayList<Booking>();
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenAnswer(invocation -> savedBookings);
    when(bookingRepository.save(any(Booking.class)))
        .thenAnswer(
            invocation -> {
              var booking = invocation.getArgument(0, Booking.class);
              savedBookings.add(booking);
              return booking;
            });

    bookingService.book(requestAt(10, 20), FIRST_USER, "first-key");
    bookingService.book(requestAt(20, 30), SECOND_USER, "second-key");

    assertThat(savedBookings).hasSize(2);
  }

  @Requirement("KARTY-36")
  @Test
  void rejectsABookingThatStartsBeforeThePreviousBookingEnds() {
    var existing = bookingAt(10, 20, FIRST_USER);
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(List.of(existing));

    assertThatThrownBy(() -> bookingService.book(requestAt(19, 29), SECOND_USER, KEY))
        .isInstanceOf(KartUnavailableException.class)
        .hasMessage("The kart is no longer available.");

    verify(bookingRepository, never()).save(any(Booking.class));
  }

  @Requirement("KARTY-36")
  @Test
  void rejectsAnUnavailableKart() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.RESERVED, true, false));
    assertUnavailable();
  }

  @Requirement("KARTY-36")
  @Test
  void rejectsAnInactiveKart() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, false, false));
    assertUnavailable();
  }

  @Requirement("KARTY-36")
  @Test
  void rejectsABookingWhenTheLockedUserAccountIsInactive() {
    when(userAccountRepository.lockById(FIRST_USER))
        .thenReturn(Optional.of(user(FIRST_USER, false)));

    assertThatThrownBy(() -> bookingService.book(requestAt(10, 20), FIRST_USER, KEY))
        .isInstanceOf(BookingValidationException.class)
        .hasMessage("User account is inactive.");

    verify(hubRepository, never()).reserveKart(HUB_ID, KART_ID);
  }

  @Requirement("KARTY-36")
  @Test
  void rejectsABookableKartBelowTheMinimumBattery() {
    givenKart(new Kart(KART_ID, "Kart 1", 19, KartStatus.AVAILABLE, true, false));
    assertUnavailable();
  }

  @Requirement("KARTY-36")
  @Test
  void rejectsAKartWithACriticalFault() {
    givenKart(new Kart(KART_ID, "Kart 1", 80, KartStatus.AVAILABLE, true, true));
    assertUnavailable();
  }

  @Requirement("KARTY-36")
  @Test
  void compensatesTheAuthorizationWhenFinalizationFails() {
    doThrow(new IllegalStateException("database unavailable"))
        .when(bookingRepository)
        .save(any(Booking.class));

    assertThatThrownBy(() -> bookingService.book(requestAt(10, 20), FIRST_USER, KEY))
        .isInstanceOf(IllegalStateException.class);

    verify(deposits).release(any(), any());
  }

  @Requirement({"KARTY-36", "KARTY-44"})
  @Test
  void usesTheConfiguredMaximumDuration() {
    when(municipalRulesService.maximumReservationDurationMinutes()).thenReturn(30L);

    assertThatThrownBy(() -> bookingService.book(requestAt(10, 41), FIRST_USER, KEY))
        .isInstanceOf(BookingValidationException.class)
        .hasMessage("Maximum permitted rental duration: 30 minutes");
  }

  @Requirement({"KARTY-42", "BR12"})
  @Test
  void rejectsReusingAnIdempotencyKeyWithADifferentPayload() {
    attempt = new PaymentAttemptEntity(
        UUID.randomUUID(), FIRST_USER, KEY, "different-hash", PaymentAttemptType.BOOKING, HUB_ID,
        KART_ID, NOW);
    when(attempts.findByKey(FIRST_USER, KEY)).thenReturn(Optional.of(attempt));

    assertThatThrownBy(() -> bookingService.book(requestAt(10, 20), FIRST_USER, KEY))
        .isInstanceOf(PaymentAttemptService.IdempotencyConflictException.class);
  }

  private DepositAuthorizationService.DepositOutcome authorizedDeposit() {
    if (attempt.getState() == PaymentAttemptState.CREATED) {
      attempt.transitionTo(PaymentAttemptState.AUTHORIZATION_PENDING, NOW);
      attempt.transitionTo(PaymentAttemptState.AUTHORIZED, NOW);
    }
    var authorization = authorization();
    attempt.attachAuthorization(authorization.getId(), NOW);
    return new DepositAuthorizationService.DepositOutcome(
        authorization,
        AuthorizationResult.authorized("pi_123", "requires_capture", NOW.plusSeconds(3600)));
  }

  private AuthorizationEntity authorization() {
    return new AuthorizationEntity(
        UUID.randomUUID(),
        attempt.getId(),
        FIRST_USER,
        attempt.getBookingId(),
        null,
        1,
        2000,
        "eur",
        "simulated",
        "sim_pi_1",
        "requires_capture",
        AuthorizationStatus.AUTHORIZED,
        NOW.plusSeconds(7 * 24 * 3600),
        NOW);
  }

  private void assertUnavailable() {
    assertThatThrownBy(() -> bookingService.book(requestAt(10, 20), FIRST_USER, KEY))
        .isInstanceOf(KartUnavailableException.class)
        .hasMessage("The kart is no longer available.");

    verify(deposits, never()).authorize(any());
    verify(bookingRepository, never()).save(any(Booking.class));
  }

  private void givenKart(Kart kart) {
    lenient()
        .when(hubRepository.findById(HUB_ID))
        .thenReturn(Optional.of(new Hub(HUB_ID, "Central Hub", "Main Street", 10, List.of(kart))));
  }

  private UserAccount user(UUID id, boolean active) {
    return new UserAccount(id, "rider", "rider@example.com", "hash", UserRole.END_USER, active);
  }

  private BookingRequest requestAt(long startMinute, long endMinute) {
    var start = NOW.plusSeconds(startMinute * 60);
    return new BookingRequest(
        HUB_ID, KART_ID, start, start.plusSeconds((endMinute - startMinute) * 60));
  }

  private Booking bookingAt(long startMinute, long endMinute, UUID userId) {
    var request = requestAt(startMinute, endMinute);
    return new Booking(
        UUID.randomUUID(), userId, request.hubId(), request.kartId(), request.startsAt(),
        request.endsAt(), BookingStatus.ACTIVE);
  }
}
