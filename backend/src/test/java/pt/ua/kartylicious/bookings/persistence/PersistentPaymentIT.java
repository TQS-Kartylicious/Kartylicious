package pt.ua.kartylicious.bookings.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pt.ua.kartylicious.bookings.BookingRequest;
import pt.ua.kartylicious.bookings.BookingService;
import pt.ua.kartylicious.bookings.PaymentMethodValidationException;
import pt.ua.kartylicious.bookings.ReservationLifecycleService;
import pt.ua.kartylicious.bookings.port.BookingRepository;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.hubs.FleetTelemetryService;
import pt.ua.kartylicious.hubs.TelemetryObservation;
import pt.ua.kartylicious.payments.SettlementService;
import pt.ua.kartylicious.payments.persistence.PaymentStore;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import pt.ua.kartylicious.rides.RideCompletionRequest;
import pt.ua.kartylicious.rides.RideRequest;
import pt.ua.kartylicious.rides.RideService;

@SpringBootTest
@Testcontainers
@Import(PersistentPaymentIT.FixedClock.class)
class PersistentPaymentIT {
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");
  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000101");
  private static final UUID DECLINED = UUID.fromString("00000000-0000-0000-0000-000000000102");
  private static final String HUB = "central-square";
  private static final String KART = "K-101";
  private static final String VISA_TOKEN = "simsetup_visa_4242_12_2099";
  private static final String MASTERCARD_TOKEN = "simsetup_mastercard_4444_12_2099";

  @Container
  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

  @Autowired private PaymentPort payments;
  @Autowired private PaymentStore store;
  @Autowired private BookingService bookings;
  @Autowired private ReservationLifecycleService lifecycle;
  @Autowired private BookingRepository bookingRepository;
  @Autowired private RideService rides;
  @Autowired private SettlementService settlements;
  @Autowired private FleetTelemetryService telemetry;
  @Autowired private UserAccountRepository users;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager transactions;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    registry.add("payment.simulated.decline-user-id", DECLINED::toString);
    registry.add("municipal.rules.base-fare", () -> "2.00");
    registry.add("municipal.rules.per-minute-rate", () -> "0.50");
    registry.add("municipal.rules.overtime-fee", () -> "3.00");
    registry.add("municipal.rules.maximum-ride-duration-minutes", () -> "60");
  }

  @BeforeEach
  void resetSyntheticState() {
    jdbc.update("delete from stripe_webhook_events");
    jdbc.update("delete from ride_settlements");
    jdbc.update("delete from payment_operations");
    jdbc.update("delete from payment_authorization_generations");
    jdbc.update("delete from payment_attempts");
    jdbc.update("delete from payment_instruments");
    jdbc.update("delete from payment_customers");
    jdbc.update("delete from rides");
    jdbc.update("delete from bookings");
    jdbc.update("""
        update karts set hub_id = 'central-square', status = 'AVAILABLE', battery_level = 84,
          locked = true, active = true, critical_fault = false, telemetry_hub_id = null,
          telemetry_recorded_at = null where id = 'K-101'
        """);
    jdbc.update("""
        update karts set hub_id = 'central-square', status = 'AVAILABLE', battery_level = 84,
          locked = true, active = true, critical_fault = false, telemetry_hub_id = null,
          telemetry_recorded_at = null where id = 'K-102'
        """);
    for (var user : List.of(USER, DECLINED)) {
      users.save(new UserAccount(user, "payment-" + user, user + "@example.test", "unused",
          UserRole.END_USER));
    }
  }

  @Test
  @Requirement({"KARTY-42", "BR7", "BR12"})
  void bookingAuthorizationIsDurableAndIdempotencyKeyReplaysTheSameAttempt() {
    configurePaymentMethod(USER);
    var key = UUID.randomUUID().toString();

    var first = bookings.book(window(10, 20), USER, key);
    var replay = bookings.book(window(10, 20), USER, key);

    assertThat(replay.id()).isEqualTo(first.id());
    assertThat(count("bookings")).isEqualTo(1);
    assertThat(count("payment_attempts")).isEqualTo(1);
    assertThat(count("payment_authorization_generations where status = 'AUTHORIZED'")).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select amount_minor from payment_authorization_generations where booking_id = ?",
                Long.class,
                first.id()))
        .isEqualTo(2000L);
    assertThat(
            jdbc.queryForObject(
                "select capture_before from payment_authorization_generations where booking_id = ?",
                Timestamp.class,
                first.id()))
        .isNotNull();
    assertThatThrownBy(() -> bookings.book(window(20, 30), USER, key))
        .hasMessage("This Idempotency-Key was already used with a different request.");
  }

  @Test
  @Requirement({"KARTY-42", "BR12"})
  void idempotencyKeyIsScopedPerUserAndRequiredForBookingAndStart() {
    configurePaymentMethod(USER);
    var secondUser = UUID.fromString("00000000-0000-0000-0000-000000000103");
    users.save(
        new UserAccount(secondUser, "payment-second", secondUser + "@example.test", "unused",
            UserRole.END_USER));
    configurePaymentMethod(secondUser);
    var key = UUID.randomUUID().toString();

    assertThat(bookings.book(window(10, 20), USER, key).kartId()).isEqualTo(KART);
    assertThat(
            bookings.book(new BookingRequest(HUB, "K-102", NOW.plusSeconds(600),
                NOW.plusSeconds(1200)), secondUser, key).kartId())
        .isEqualTo("K-102");

    assertThatThrownBy(() -> bookings.book(window(20, 30), USER, " "))
        .hasMessage("An Idempotency-Key header is required.");
    assertThatThrownBy(() -> rides.start(new RideRequest(HUB, "K-102"), USER, null))
        .hasMessage("An Idempotency-Key header is required.");
  }

  @Test
  @Requirement({"KARTY-36", "KARTY-37", "KARTY-43"})
  void configuredDeclineCreatesNeitherBookingNorRideNorAnAuthorizedHold() {
    configurePaymentMethod(DECLINED);

    assertThatThrownBy(() -> bookings.book(window(10, 20), DECLINED, newKey()))
        .hasMessage("The security deposit could not be authorized.");
    assertThatThrownBy(() -> rides.start(new RideRequest(HUB, KART), DECLINED, newKey()))
        .hasMessage("The security deposit could not be authorized.");

    assertThat(count("bookings")).isZero();
    assertThat(count("rides")).isZero();
    assertThat(count("payment_authorization_generations where status = 'AUTHORIZED'")).isZero();
    assertThat(count("payment_attempts where state = 'DECLINED'")).isEqualTo(2);
    assertThat(kartStatus()).isEqualTo("AVAILABLE");
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void missingMethodBlocksNewBookingAndImmediateRideWithoutChangingKartOrCreatingHolds() {
    assertThatThrownBy(() -> bookings.book(window(10, 20), USER, newKey()))
        .hasMessage("Add a payment method first.");
    assertThatThrownBy(() -> rides.start(new RideRequest(HUB, KART), USER, newKey()))
        .hasMessage("Add a payment method first.");

    assertThat(count("bookings")).isZero();
    assertThat(count("rides")).isZero();
    assertThat(count("payment_attempts")).isZero();
    assertThat(count("payment_authorization_generations")).isZero();
    assertThat(kartStatus()).isEqualTo("AVAILABLE");
  }

  @Test
  @Requirement({"KARTY-37", "KARTY-38", "KARTY-43"})
  void reservationAuthorizationIsReusedForReservedRideAndSettledOnce() {
    var bookingId = reserve();
    assertThat(authorizationStatusForBooking(bookingId)).isEqualTo("AUTHORIZED");
    makeCurrent(bookingId);
    var ride = rides.start(new RideRequest(HUB, KART, bookingId), USER, newKey()).id();

    assertThat(bookingStatus(bookingId)).isEqualTo("COMPLETED");
    assertThat(count("payment_authorization_generations")).isEqualTo(1);
    assertThat(authorizationStatusForBooking(bookingId)).isEqualTo("AUTHORIZED");
    assertThat(kartStatus()).isEqualTo("IN_USE");
    prepareReturn(ride, 10);

    var completion = rides.end(ride, new RideCompletionRequest(HUB), USER);

    assertThat(completion.finalCharge()).isEqualByComparingTo("7.00");
    assertThat(completion.settled()).isTrue();
    assertThat(completion.paymentStatus()).isEqualTo("SETTLED");
    assertThat(authorizationStatusForBooking(bookingId)).isEqualTo("CAPTURED");
    assertThat(settlementStatus(ride)).isEqualTo("SETTLED");
    assertThat(settlementLong(ride, "fare_minor")).isEqualTo(700L);
    assertThat(settlementLong(ride, "deposit_captured_minor")).isEqualTo(700L);
    assertThat(settlementLong(ride, "released_minor")).isEqualTo(1300L);
    assertThat(settlementLong(ride, "paid_minor")).isEqualTo(700L);
    assertThat(rides.receipt(ride, USER).fare()).isEqualTo(completion.fare());
    assertThat(count("payment_authorization_generations")).isEqualTo(1);
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void fareAboveDepositCapturesTwentyAndChargesTheOverageSeparatelyOnce() {
    configurePaymentMethod(USER);
    var ride = rides.start(new RideRequest(HUB, KART), USER, newKey()).id();
    prepareReturn(ride, 50);

    var completion = rides.end(ride, new RideCompletionRequest(HUB), USER);

    assertThat(completion.finalCharge()).isEqualByComparingTo("27.00");
    assertThat(completion.settled()).isTrue();
    assertThat(completion.paymentStatus()).isEqualTo("SETTLED");
    assertThat(settlementLong(ride, "deposit_captured_minor")).isEqualTo(2000L);
    assertThat(settlementLong(ride, "additional_charge_minor")).isEqualTo(700L);
    assertThat(settlementLong(ride, "released_minor")).isZero();
    assertThat(settlementLong(ride, "paid_minor")).isEqualTo(2700L);
    assertThat(operationTypes(ride))
        .containsExactly("AUTHORIZE_DEPOSIT", "CAPTURE_DEPOSIT", "ADDITIONAL_CHARGE");

    var replay = settlements.settle(ride, USER, ride, 2700L);
    assertThat(replay.settled()).isTrue();
    assertThat(operationTypes(ride))
        .containsExactly("AUTHORIZE_DEPOSIT", "CAPTURE_DEPOSIT", "ADDITIONAL_CHARGE");
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void riderSelectedDepositCapsCaptureAndChargesAnyFareOverage() {
    configurePaymentMethod(USER);
    var ride =
        rides
            .start(
                new RideRequest(HUB, KART, null, new BigDecimal("5.00")),
                USER,
                newKey())
            .id();
    prepareReturn(ride, 50);

    var completion = rides.end(ride, new RideCompletionRequest(HUB), USER);

    assertThat(
            jdbc.queryForObject(
                "select amount_minor from payment_authorization_generations where ride_id = ?",
                Long.class,
                ride))
        .isEqualTo(500L);
    assertThat(completion.finalCharge()).isEqualByComparingTo("27.00");
    assertThat(completion.settled()).isTrue();
    assertThat(settlementLong(ride, "deposit_captured_minor")).isEqualTo(500L);
    assertThat(settlementLong(ride, "additional_charge_minor")).isEqualTo(2200L);
    assertThat(settlementLong(ride, "released_minor")).isZero();
    assertThat(settlementLong(ride, "paid_minor")).isEqualTo(2700L);
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void rejectsDepositsBelowFiveEurosBeforeCreatingPaymentAttempt() {
    configurePaymentMethod(USER);

    assertThatThrownBy(
            () ->
                bookings.book(
                    new BookingRequest(
                        HUB,
                        KART,
                        NOW.plusSeconds(600),
                        NOW.plusSeconds(1200),
                        new BigDecimal("4.99")),
                    USER,
                    newKey()))
        .hasMessage("The minimum deposit is €5.00.");

    assertThat(count("payment_attempts")).isZero();
    assertThat(count("payment_authorization_generations")).isZero();
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void expiredAuthorizationIsReconciledAndChargedInFullOffSession() {
    configurePaymentMethod(USER);
    var ride = rides.start(new RideRequest(HUB, KART), USER, newKey()).id();
    jdbc.update(
        "update payment_authorization_generations set capture_before = ? where ride_id = ?",
        Timestamp.from(NOW.minusSeconds(1)),
        ride);
    prepareReturn(ride, 10);

    var completion = rides.end(ride, new RideCompletionRequest(HUB), USER);

    assertThat(completion.settled()).isTrue();
    assertThat(settlementLong(ride, "deposit_captured_minor")).isZero();
    assertThat(settlementLong(ride, "additional_charge_minor")).isEqualTo(700L);
    assertThat(settlementLong(ride, "paid_minor")).isEqualTo(700L);
    assertThat(operationTypes(ride))
        .containsExactly("AUTHORIZE_DEPOSIT", "FULL_FARE_RECOVERY_CHARGE");
  }

  @Test
  @Requirement({"KARTY-38", "KARTY-42"})
  void paymentFailureDoesNotBlockRideReturnAndLeavesSettlementPartiallyPaid() {
    configurePaymentMethod(USER);
    var ride = rides.start(new RideRequest(HUB, KART), USER, newKey()).id();
    jdbc.update("delete from payment_instruments where user_id = ?", USER);
    prepareReturn(ride, 50);

    var completion = rides.end(ride, new RideCompletionRequest(HUB), USER);

    assertThat(completion.status()).isEqualTo("COMPLETED");
    assertThat(completion.kartStatus()).isEqualTo("AVAILABLE");
    assertThat(completion.settled()).isFalse();
    assertThat(completion.paymentStatus()).isEqualTo("PARTIALLY_PAID");
    assertThat(rideStatus(ride)).isEqualTo("COMPLETED");
    assertThat(settlementStatus(ride)).isEqualTo("PARTIALLY_PAID");
    assertThat(settlementLong(ride, "deposit_captured_minor")).isEqualTo(2000L);
    assertThat(settlementLong(ride, "additional_charge_minor")).isZero();
    assertThat(settlementLong(ride, "paid_minor")).isEqualTo(2000L);
  }

  @Test
  @Requirement({"KARTY-38", "KARTY-43"})
  void rolledBackRideCompletionRestoresAuthorizationAndParkingAndCanBeRetriedWithOvertime() {
    configurePaymentMethod(USER);
    var ride = rides.start(new RideRequest(HUB, KART), USER, newKey()).id();
    prepareReturn(ride, 61);
    transaction().executeWithoutResult(tx -> {
      assertThat(rides.end(ride, new RideCompletionRequest(HUB), USER).finalCharge())
          .isEqualByComparingTo("35.50");
      assertThat(authorizationStatusForRide(ride)).isEqualTo("CAPTURED");
      assertThat(settlementStatus(ride)).isEqualTo("SETTLED");
      tx.setRollbackOnly();
    });

    assertThat(authorizationStatusForRide(ride)).isEqualTo("AUTHORIZED");
    assertThat(count("ride_settlements")).isZero();
    assertThat(count("rides where base_fare is not null or duration_charge is not null "
        + "or overtime_fee is not null")).isZero();
    assertThat(kartStatus()).isEqualTo("IN_USE");
    assertThat(rides.activeRide(USER).orElseThrow().id()).isEqualTo(ride);

    var completion = rides.end(ride, new RideCompletionRequest(HUB), USER);
    assertThat(completion.settled()).isTrue();
    assertThat(authorizationStatusForRide(ride)).isEqualTo("CAPTURED");
    assertThat(settlementStatus(ride)).isEqualTo("SETTLED");
    assertThat(completion.finalCharge()).isEqualByComparingTo("35.50");
    assertThat(kartStatus()).isEqualTo("AVAILABLE");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  @Requirement({"KARTY-36", "KARTY-37"})
  void databaseFailureRollsBackHoldAndNewBookingOrRide(boolean booking) {
    configurePaymentMethod(USER);
    assertThatThrownBy(() -> transaction().executeWithoutResult(tx -> {
      var operation =
          booking ? reserve() : rides.start(new RideRequest(HUB, KART), USER, newKey()).id();
      assertThat(operation).isNotNull();
      jdbc.queryForObject("select 1 / 0", Integer.class);
    })).isInstanceOf(DataAccessException.class);

    assertThat(count("bookings")).isZero();
    assertThat(count("rides")).isZero();
    assertThat(count("payment_attempts")).isZero();
    assertThat(count("payment_authorization_generations")).isZero();
    assertThat(kartStatus()).isEqualTo("AVAILABLE");
  }

  @Test
  @Requirement("KARTY-40")
  void relocatedKartRecoversBatteryAndReleasesOnlyWhenItsLastHoldEnds() {
    var first = reserve();
    var second = bookings.book(window(20, 30), USER, newKey()).id();
    jdbc.update("update karts set hub_id = 'riverside-park', status = 'AVAILABLE' where id = ?", KART);
    telemetry.ingest(new TelemetryObservation(KART, "riverside-park", 19, true, false,
        NOW.minusSeconds(2)));
    assertThat(kartStatus()).isEqualTo("LOW_BATTERY");
    telemetry.ingest(new TelemetryObservation(KART, "riverside-park", 20, true, false,
        NOW.minusSeconds(1)));
    assertThat(kartStatus()).isEqualTo("RESERVED");

    bookings.cancel(first, USER);
    assertThat(kartStatus()).isEqualTo("RESERVED");
    assertThat(authorizationStatusForBooking(first)).isEqualTo("RELEASED");
    assertThat(authorizationStatusForBooking(second)).isEqualTo("AUTHORIZED");
    jdbc.update("update bookings set ends_at = ? where id = ?",
        Timestamp.from(NOW.minusSeconds(1)), second);
    lifecycle.expireKart(KART);
    assertThat(bookingStatus(first)).isEqualTo("CANCELLED");
    assertThat(bookingStatus(second)).isEqualTo("EXPIRED");
    assertThat(bookings.activeBookings(USER)).isEmpty();
    assertThat(authorizationStatusForBooking(second)).isEqualTo("RELEASED");
    assertThat(kartStatus()).isEqualTo("AVAILABLE");
    assertThat(jdbc.queryForObject("select hub_id from karts where id = ?", String.class, KART))
        .isEqualTo("riverside-park");
  }

  @ParameterizedTest
  @CsvSource({"RESERVED,84,false,AVAILABLE", "RESERVED,19,false,LOW_BATTERY",
      "RESERVED,84,true,IN_MAINTENANCE", "IN_MAINTENANCE,84,true,IN_MAINTENANCE",
      "IN_USE,84,false,IN_USE", "INACTIVE,84,false,INACTIVE", "RETIRED,84,false,RETIRED"})
  @Requirement("KARTY-36")
  void endingAtCurrentTimeExpiresAndReleasesExactlyOnce(
      String status, int battery, boolean fault, String expected) {
    var hold = reserve();
    endAtNow(hold);
    jdbc.update("update karts set status = ?, battery_level = ?, critical_fault = ? where id = ?",
        status, battery, fault, KART);

    lifecycle.expireKart(KART);
    assertThat(bookingStatus(hold)).isEqualTo("EXPIRED");
    assertThat(authorizationStatusForBooking(hold)).isEqualTo("RELEASED");
    assertThat(kartStatus()).isEqualTo(expected);

    var originalRelease = Timestamp.from(NOW.minusSeconds(45));
    jdbc.update(
        "update payment_authorization_generations set updated_at = ? where booking_id = ?",
        originalRelease,
        hold);
    lifecycle.expireKart(KART);

    assertThat(
            jdbc.queryForObject(
                "select updated_at from payment_authorization_generations where booking_id = ?",
                Timestamp.class,
                hold))
        .isEqualTo(originalRelease);
    assertThat(bookingStatus(hold)).isEqualTo("EXPIRED");
    assertThat(kartStatus()).isEqualTo(expected);
    assertThat(count("payment_authorization_generations")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-36")
  void expiryPreservesFutureReservationAndItsDeposit() {
    var due = reserve();
    var future = bookings.book(window(20, 30), USER, newKey()).id();
    endAtNow(due);

    lifecycle.expireKart(KART);

    assertThat(bookingStatus(due)).isEqualTo("EXPIRED");
    assertThat(authorizationStatusForBooking(due)).isEqualTo("RELEASED");
    assertThat(bookingStatus(future)).isEqualTo("ACTIVE");
    assertThat(authorizationStatusForBooking(future)).isEqualTo("AUTHORIZED");
    assertThat(kartStatus()).isEqualTo("RESERVED");
  }

  @Test
  @Requirement("KARTY-36")
  void failedExpiryRollsBackReservationPaymentAndKartAndCanBeRetried() {
    var hold = reserve();
    endAtNow(hold);

    assertThatThrownBy(() -> transaction().executeWithoutResult(tx -> {
      lifecycle.expireKart(KART);
      assertThat(bookingStatus(hold)).isEqualTo("EXPIRED");
      // Provider release runs after commit; a rolled-back transaction must not release the hold.
      assertThat(authorizationStatusForBooking(hold)).isEqualTo("AUTHORIZED");
      jdbc.queryForObject("select 1 / 0", Integer.class);
    })).isInstanceOf(DataAccessException.class);

    assertThat(bookingStatus(hold)).isEqualTo("ACTIVE");
    assertThat(authorizationStatusForBooking(hold)).isEqualTo("AUTHORIZED");
    assertThat(kartStatus()).isEqualTo("RESERVED");
    lifecycle.expireKart(KART);
    assertThat(bookingStatus(hold)).isEqualTo("EXPIRED");
    assertThat(authorizationStatusForBooking(hold)).isEqualTo("RELEASED");
    assertThat(kartStatus()).isEqualTo("AVAILABLE");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  @Requirement({"KARTY-36", "KARTY-37", "KARTY-40"})
  void concurrentExpiryAndCancellationOrStartCannotConsumeExpiredReservation(boolean cancel)
      throws Exception {
    var hold = reserve();
    endAtNow(hold);
    var ready = new CountDownLatch(2);
    var start = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var expiry = executor.submit(() -> {
        ready.countDown();
        assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
        lifecycle.expireKart(KART);
        return null;
      });
      var competing = executor.submit(() -> {
        ready.countDown();
        assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
        if (cancel) {
          assertThatThrownBy(() -> bookings.cancel(hold, USER))
              .isInstanceOf(RuntimeException.class).hasMessageContaining("cancel");
        } else {
          assertThatThrownBy(() -> rides.start(new RideRequest(HUB, KART, hold), USER, newKey()))
              .isInstanceOf(RuntimeException.class).hasMessageContaining("available");
        }
        return null;
      });
      var bothReady = ready.await(5, TimeUnit.SECONDS);
      start.countDown();
      assertThat(bothReady).isTrue();
      competing.get(10, TimeUnit.SECONDS);
      expiry.get(10, TimeUnit.SECONDS);
    }

    assertThat(bookingStatus(hold)).isEqualTo("EXPIRED");
    assertThat(authorizationStatusForBooking(hold)).isEqualTo("RELEASED");
    assertThat(kartStatus()).isEqualTo("AVAILABLE");
    assertThat(count("rides")).isZero();
  }

  @Test
  @Requirement({"KARTY-37", "KARTY-42"})
  void reservationWithoutAHoldCannotStartARide() {
    var hold = reserve();
    makeCurrent(hold);
    jdbc.update("delete from payment_authorization_generations where booking_id = ?", hold);

    assertThatThrownBy(() -> rides.start(new RideRequest(HUB, KART, hold), USER, newKey()))
        .hasMessage("This reservation's deposit authorization needs renewal before the ride can start.");
    assertThat(bookingStatus(hold)).isEqualTo("ACTIVE");
    assertThat(kartStatus()).isEqualTo("RESERVED");
    assertThat(count("rides")).isZero();
  }

  @Test
  @Requirement("KARTY-38")
  void replacementAdapterCanReadPreviouslyCommittedHold() {
    configurePaymentMethod(USER);
    var hold = reserve();
    var providerIntent =
        jdbc.queryForObject(
            "select provider_intent_id from payment_authorization_generations where booking_id = ?",
            String.class,
            hold);

    var replacement =
        new SimulatedPaymentAdapter(store, Clock.fixed(NOW, ZoneOffset.UTC), "");

    assertThat(replacement.hasPaymentMethod(USER)).isTrue();
    assertThat(replacement.findPaymentMethod(USER).orElseThrow().brand()).isEqualTo("Visa");
    assertThat(replacement.retrieveAuthorization(providerIntent).authorized()).isTrue();
  }

  @Test
  @Requirement({"KARTY-42", "BR7"})
  void replacementTokenIsUsedForNewAuthorizationsWithoutChangingExistingHold() {
    configurePaymentMethod(USER);
    var firstBooking = reserve();
    var originalStatus = authorizationStatusForBooking(firstBooking);

    var updated = payments.completeSetup(USER, MASTERCARD_TOKEN).orElseThrow();
    var secondBooking =
        bookings.book(window(20, 30), USER, newKey()).id();

    assertThat(updated.brand()).isEqualTo("Mastercard");
    assertThat(payments.findPaymentMethod(USER).orElseThrow().brand()).isEqualTo("Mastercard");
    assertThat(authorizationStatusForBooking(secondBooking)).isEqualTo("AUTHORIZED");
    assertThat(authorizationStatusForBooking(firstBooking)).isEqualTo(originalStatus);
    assertThat(count("payment_instruments where status = 'ACTIVE'")).isEqualTo(1);
    assertThat(count("payment_instruments")).isEqualTo(2);
    assertThat(count("payment_authorization_generations")).isEqualTo(2);
  }

  @Test
  @Requirement("KARTY-42")
  void invalidMethodUpdatePreservesExistingInstrument() {
    configurePaymentMethod(USER);
    var originalMethod = payments.findPaymentMethod(USER).orElseThrow();

    assertThatThrownBy(() -> payments.completeSetup(USER, "4111111111111112"))
        .isInstanceOf(PaymentMethodValidationException.class)
        .hasMessage("Invalid payment method setup.");

    assertThat(payments.findPaymentMethod(USER)).contains(originalMethod);
    assertThat(count("payment_instruments where status = 'ACTIVE'")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-42")
  void paymentTablesContainNoCardNumberOrCvvColumns() {
    for (var table : List.of("payment_instruments", "payment_customers", "payment_operations")) {
      var columns =
          jdbc.queryForList(
              """
              select column_name from information_schema.columns
              where table_name = ?
              """,
              String.class,
              table);

      assertThat(columns).doesNotContain("card_number", "pan", "cvv", "cvc");
    }
    var instrumentColumns =
        jdbc.queryForList(
            """
            select column_name from information_schema.columns
            where table_name = 'payment_instruments'
            """,
            String.class);
    assertThat(instrumentColumns)
        .contains("user_id", "provider_method_id", "brand", "last_four",
            "expiration_month", "expiration_year", "status");
  }

  private void configurePaymentMethod(UUID userId) {
    if (!payments.hasPaymentMethod(userId)) {
      var session = payments.createSetupSession(userId);
      assertThat(session.setupIntentId()).isEqualTo(VISA_TOKEN);
      payments.completeSetup(userId, VISA_TOKEN).orElseThrow();
    }
  }

  private String newKey() {
    return UUID.randomUUID().toString();
  }

  private TransactionTemplate transaction() {
    return new TransactionTemplate(transactions);
  }

  private BookingRequest window(long start, long end) {
    return new BookingRequest(HUB, KART, NOW.plusSeconds(start * 60), NOW.plusSeconds(end * 60));
  }

  private UUID reserve() {
    configurePaymentMethod(USER);
    return bookings.book(window(10, 20), USER, newKey()).id();
  }

  private void makeCurrent(UUID booking) {
    jdbc.update("update bookings set starts_at = ? where id = ?",
        Timestamp.from(NOW.minusSeconds(60)), booking);
  }

  private void endAtNow(UUID booking) {
    jdbc.update("update bookings set starts_at = ?, ends_at = ? where id = ?",
        Timestamp.from(NOW.minusSeconds(60)), Timestamp.from(NOW), booking);
  }

  private String bookingStatus(UUID booking) {
    return bookingRepository.findById(booking).orElseThrow().status().name();
  }

  private void prepareReturn(UUID ride, long minutes) {
    jdbc.update("update rides set started_at = ? where id = ?",
        Timestamp.from(NOW.minusSeconds(minutes * 60)), ride);
    telemetry.ingest(new TelemetryObservation(KART, HUB, 84, false, false, NOW.minusSeconds(1)));
  }

  private String authorizationStatusForBooking(UUID bookingId) {
    return jdbc.queryForObject(
        "select status from payment_authorization_generations "
            + "where booking_id = ? order by generation desc limit 1",
        String.class,
        bookingId);
  }

  private String authorizationStatusForRide(UUID rideId) {
    return jdbc.queryForObject(
        "select status from payment_authorization_generations "
            + "where ride_id = ? order by generation desc limit 1",
        String.class,
        rideId);
  }

  private String settlementStatus(UUID ride) {
    return jdbc.queryForObject(
        "select status from ride_settlements where ride_id = ?", String.class, ride);
  }

  private Long settlementLong(UUID ride, String column) {
    return jdbc.queryForObject(
        "select " + column + " from ride_settlements where ride_id = ?", Long.class, ride);
  }

  private List<String> operationTypes(UUID ride) {
    return jdbc.queryForList(
        "select type from payment_operations where ride_id = ? order by created_at",
        String.class,
        ride);
  }

  private String rideStatus(UUID ride) {
    return jdbc.queryForObject("select status from rides where id = ?", String.class, ride);
  }

  private String kartStatus() {
    return jdbc.queryForObject("select status from karts where id = ?", String.class, KART);
  }

  private int count(String tableExpression) {
    return jdbc.queryForObject("select count(*) from " + tableExpression, Integer.class);
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class FixedClock {
    @Bean
    @Primary
    Clock paymentTestClock() {
      return Clock.fixed(NOW, ZoneOffset.UTC);
    }
  }
}
