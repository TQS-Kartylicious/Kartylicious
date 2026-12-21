package pt.ua.kartylicious.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import pt.ua.kartylicious.bookings.port.CardTokenizationResult;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentServiceUnavailableException;
import pt.ua.kartylicious.payments.port.PaymentMethodRepository;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@ExtendWith(MockitoExtension.class)
class PaymentMethodServiceTest {
  private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000201");

  @Mock private PaymentMethodRepository repository;
  @Mock private PaymentPort paymentPort;
  @Mock private UserAccountRepository userAccountRepository;

  private PaymentMethodService service;

  @BeforeEach
  void setUp() {
    service =
        new PaymentMethodService(
            repository,
            paymentPort,
            userAccountRepository,
            new CardValidator(CLOCK),
            CLOCK);
  }

  private void stubLockedAccount() {
    when(userAccountRepository.lockById(ACCOUNT_ID))
        .thenReturn(
            Optional.of(
                new UserAccount(
                    ACCOUNT_ID,
                    "enduser",
                    "enduser@example.com",
                    "hash",
                    UserRole.END_USER)));
  }

  @Test
  @Requirement("KARTY-42")
  void saveTokenizesAndStoresOnlyMaskedMetadata() {
    stubLockedAccount();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());
    when(paymentPort.tokenize(any()))
        .thenReturn(Optional.of(new CardTokenizationResult("tok_internal", "Visa", "4242")));
    when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    var saved = service.save(validRequest(), ACCOUNT_ID);

    assertThat(saved.accountId()).isEqualTo(ACCOUNT_ID);
    assertThat(saved.token()).isEqualTo("tok_internal");
    assertThat(saved.brand()).isEqualTo("Visa");
    assertThat(saved.lastFourDigits()).isEqualTo("4242");
    assertThat(saved.expiryMonth()).isEqualTo(12);
    assertThat(saved.expiryYear()).isEqualTo(2030);
    assertThat(saved.createdAt()).isEqualTo(NOW);
    assertThat(saved.version()).isZero();

    var captor = ArgumentCaptor.forClass(PaymentMethod.class);
    verify(repository).save(captor.capture());
    assertThat(captor.getValue().toString()).doesNotContain("4242424242424242");
    assertThat(captor.getValue().toString()).contains("lastFourDigits=4242");
    assertThat(validRequest().toString()).doesNotContain("4242424242424242").doesNotContain("123");
  }

  @Test
  @Requirement("KARTY-42")
  void saveRejectsADuplicateAccountCard() {
    stubLockedAccount();
    when(repository.findByAccountId(ACCOUNT_ID))
        .thenReturn(Optional.of(existingMethod()));

    assertThatThrownBy(() -> service.save(validRequest(), ACCOUNT_ID))
        .isInstanceOf(PaymentMethodAlreadyExistsException.class)
        .hasMessage("A payment method is already saved.");

    verify(paymentPort, never()).tokenize(any());
    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void saveRejectsInvalidDetailsBeforeTokenizing() {
    stubLockedAccount();
    var request = new PaymentMethodRequest("4242424242424241", 12, 2030, "123");

    assertThatThrownBy(() -> service.save(request, ACCOUNT_ID))
        .isInstanceOf(InvalidCardDetailsException.class)
        .hasMessage("Invalid card details");

    verify(paymentPort, never()).tokenize(any());
    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void saveRejectsACardTheSimulatorRefusesToTokenize() {
    stubLockedAccount();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());
    when(paymentPort.tokenize(any())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.save(validRequest(), ACCOUNT_ID))
        .isInstanceOf(InvalidCardDetailsException.class)
        .hasMessage("Invalid card details");

    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void savePropagatesAPaymentServiceOutageWithoutSaving() {
    stubLockedAccount();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());
    doThrow(new PaymentServiceUnavailableException()).when(paymentPort).tokenize(any());

    assertThatThrownBy(() -> service.save(validRequest(), ACCOUNT_ID))
        .isInstanceOf(PaymentServiceUnavailableException.class)
        .hasMessage("Payment service unavailable. Please try again later.");

    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void saveTranslatesAUniqueConstraintRaceIntoADuplicateConflict() {
    stubLockedAccount();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());
    when(paymentPort.tokenize(any()))
        .thenReturn(Optional.of(new CardTokenizationResult("tok_internal", "Visa", "4242")));
    when(repository.save(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

    assertThatThrownBy(() -> service.save(validRequest(), ACCOUNT_ID))
        .isInstanceOf(PaymentMethodAlreadyExistsException.class);
  }

  @Test
  @Requirement("KARTY-42")
  void findReturnsTheSavedMethod() {
    when(repository.findByAccountId(ACCOUNT_ID))
        .thenReturn(Optional.of(existingMethod()));

    assertThat(service.find(ACCOUNT_ID)).isPresent();
  }

  @Test
  @Requirement("KARTY-42")
  void toResponseComputesTheExpiredIndicator() {
    var expired = existingMethod();
    var active =
        new PaymentMethod(
            expired.id(),
            expired.accountId(),
            expired.token(),
            expired.brand(),
            expired.lastFourDigits(),
            1,
            2027,
            0L,
            NOW,
            NOW);

    assertThat(service.toResponse(expired).expired()).isTrue();
    assertThat(service.toResponse(active).expired()).isFalse();
  }

  @Test
  @Requirement("KARTY-42")
  void toResponseMarksTheSavedCardExpiredOnceTheUtcMonthEnds() {
    var card =
        new PaymentMethod(
            UUID.randomUUID(),
            ACCOUNT_ID,
            "tok_internal",
            "Visa",
            "4242",
            12,
            2026,
            0L,
            NOW,
            NOW);
    var nextMonth =
        Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC);
    var nextMonthService =
        new PaymentMethodService(
            repository,
            paymentPort,
            userAccountRepository,
            new CardValidator(nextMonth),
            nextMonth);

    assertThat(service.toResponse(card).expired()).isFalse();
    assertThat(nextMonthService.toResponse(card).expired()).isTrue();
  }

  private PaymentMethodRequest validRequest() {
    return new PaymentMethodRequest("4242 4242 4242 4242", 12, 2030, "123");
  }

  private PaymentMethod existingMethod() {
    return new PaymentMethod(
        UUID.randomUUID(),
        ACCOUNT_ID,
        "tok_internal",
        "Visa",
        "4242",
        1,
        2026,
        0L,
        NOW,
        NOW);
  }
}
