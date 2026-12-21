package pt.ua.kartylicious.bookings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.ua.kartylicious.bookings.port.BookingRepository;
import pt.ua.kartylicious.config.MunicipalRulesProperties;
import pt.ua.kartylicious.hubs.Hub;
import pt.ua.kartylicious.hubs.Kart;
import pt.ua.kartylicious.hubs.KartReservationResult;
import pt.ua.kartylicious.hubs.KartStatus;
import pt.ua.kartylicious.hubs.port.HubRepository;
import pt.ua.kartylicious.municipal.MunicipalRulesService;
import pt.ua.kartylicious.payments.PaymentMethod;
import pt.ua.kartylicious.payments.RentalPaymentService;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;
import pt.ua.kartylicious.rides.FareCalculator;

@ExtendWith(MockitoExtension.class)
class BookingAvailabilityPairwiseTest {

  private static final String HUB_ID = "hub-1";
  private static final String KART_ID = "kart-1";
  private static final UUID USER_ID = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2099-01-01T10:00:00Z");

  @Mock private HubRepository hubRepository;

  @Mock private BookingRepository bookingRepository;

  @Mock private RentalPaymentService rentalPaymentService;

  @Mock private PaymentMethod paymentMethod;

  @Mock private UserAccountRepository userAccountRepository;

  @Mock private ReservationLifecycleService reservationLifecycleService;

  @Mock private MunicipalRulesService municipalRulesService;

  private BookingService bookingService;

  @BeforeEach
  void setUp() {
    var municipalRules = new MunicipalRulesProperties();
    when(municipalRulesService.maximumReservationDurationMinutes()).thenReturn(60L);
    when(rentalPaymentService.requireUsableMethod(USER_ID)).thenReturn(paymentMethod);
    bookingService =
        new BookingService(
            new FareCalculator(municipalRules),
            hubRepository,
            bookingRepository,
            rentalPaymentService,
            userAccountRepository,
            reservationLifecycleService,
            municipalRulesService,
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(userAccountRepository.lockById(USER_ID))
        .thenReturn(
            Optional.of(
                new UserAccount(
                    USER_ID,
                    "rider",
                    "rider@example.com",
                    "hash",
                    UserRole.END_USER)));
  }

  /**
   * Exercises the PICT model's pairwise covering set. Regenerate the tab-separated rows with:
   * {@code pict src/test/resources/pairwise/karty-36-booking-availability.pict >
   * src/test/resources/pairwise/karty-36-booking-availability.tsv}
   */
  @Requirement({"KARTY-36", "BR1"})
  @ParameterizedTest
  @CsvFileSource(
      resources = "/pairwise/karty-36-booking-availability.tsv",
      numLinesToSkip = 1,
      delimiter = '\t')
  void bookingAvailabilityMatchesKartStatusBatteryAndReservationCombination(
      String statusValue, String batteryValue, String reservationValue) {
    var status = KartStatus.valueOf(statusValue);
    var batteryLevel = batteryLevel(batteryValue);
    var existingBookings = existingBookings(reservationValue);
    var kart = new Kart(KART_ID, "Kart 1", batteryLevel, status, true, false);
    when(hubRepository.findById(HUB_ID))
        .thenReturn(Optional.of(new Hub(HUB_ID, "Central Hub", "Main Street", 10, List.of(kart))));
    when(reservationLifecycleService.activeByKart(HUB_ID, KART_ID))
        .thenReturn(existingBookings);

    var canBook =
        batteryLevel >= 20
            && (status == KartStatus.AVAILABLE
                || (status == KartStatus.RESERVED && !existingBookings.isEmpty()))
            && !"OVERLAPPING".equals(reservationValue);

    if (canBook) {
      when(hubRepository.reserveKart(HUB_ID, KART_ID))
          .thenReturn(KartReservationResult.RESERVED);
      var response = bookingService.book(requestAt(10, 20), USER_ID);

      assertThat(response.status()).isEqualTo(BookingStatus.ACTIVE.name());
      verify(bookingRepository).save(any(Booking.class));
      verify(rentalPaymentService).authorize(any(), any());
    } else {
      assertThatThrownBy(() -> bookingService.book(requestAt(10, 20), USER_ID))
          .isInstanceOf(KartUnavailableException.class);
      verify(hubRepository, never()).reserveKart(HUB_ID, KART_ID);
      verify(bookingRepository, never()).save(any(Booking.class));
      verify(rentalPaymentService, never()).authorize(any(), any());
    }
  }

  private int batteryLevel(String batteryValue) {
    return switch (batteryValue) {
      case "BELOW_MINIMUM" -> 19;
      case "AT_MINIMUM" -> 20;
      case "ABOVE_MINIMUM" -> 80;
      default -> throw new IllegalArgumentException("Unknown battery level: " + batteryValue);
    };
  }

  private List<Booking> existingBookings(String reservationValue) {
    return switch (reservationValue) {
      case "NONE" -> List.of();
      case "NON_OVERLAPPING" -> List.of(bookingAt(30, 40));
      case "OVERLAPPING" -> List.of(bookingAt(15, 25));
      default ->
          throw new IllegalArgumentException("Unknown reservation state: " + reservationValue);
    };
  }

  private BookingRequest requestAt(long startMinute, long endMinute) {
    var startsAt = NOW.plusSeconds(startMinute * 60);
    return new BookingRequest(
        HUB_ID, KART_ID, startsAt, startsAt.plusSeconds((endMinute - startMinute) * 60));
  }

  private Booking bookingAt(long startMinute, long endMinute) {
    var request = requestAt(startMinute, endMinute);
    return new Booking(
        UUID.randomUUID(),
        UUID.randomUUID(),
        HUB_ID,
        KART_ID,
        request.startsAt(),
        request.endsAt(),
        BookingStatus.ACTIVE);
  }
}
