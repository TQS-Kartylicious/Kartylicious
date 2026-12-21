package pt.ua.kartylicious.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
import pt.ua.kartylicious.payments.port.PaymentMethodConflictException;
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

  @Test
  @Requirement("KARTY-42")
  void etagCombinesIdentityAndVersion() {
    var method = existingMethod();

    assertThat(method.etag()).isEqualTo(method.id() + "-" + method.version());
  }

  @Test
  @Requirement("KARTY-42")
  void replaceUpdatesTheCardInPlaceAndRefreshesMetadata() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
    when(paymentPort.tokenize(any()))
        .thenReturn(Optional.of(new CardTokenizationResult("tok_new", "Mastercard", "4444")));
    when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    var updated = service.replace(replacementRequest(), ACCOUNT_ID, existing.etag());

    assertThat(updated.id()).isEqualTo(existing.id());
    assertThat(updated.accountId()).isEqualTo(ACCOUNT_ID);
    assertThat(updated.token()).isEqualTo("tok_new");
    verify(paymentPort).removeToken(existing.token());
    assertThat(updated.brand()).isEqualTo("Mastercard");
    assertThat(updated.lastFourDigits()).isEqualTo("4444");
    assertThat(updated.expiryMonth()).isEqualTo(11);
    assertThat(updated.expiryYear()).isEqualTo(2031);
    assertThat(updated.createdAt()).isEqualTo(existing.createdAt());
    assertThat(updated.updatedAt()).isEqualTo(NOW);
    assertThat(updated.version()).isEqualTo(existing.version());
    assertThat(updated.toString()).doesNotContain("5555555555554444").doesNotContain("456");
  }

  @Test
  @Requirement("KARTY-42")
  void replaceAllowsSameCardRenewal() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
    when(paymentPort.tokenize(any()))
        .thenReturn(Optional.of(new CardTokenizationResult("tok_renewed", "Visa", "4242")));
    when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    var updated =
        service.replace(
            new PaymentMethodRequest("4242 4242 4242 4242", 12, 2031, "123"),
            ACCOUNT_ID,
            existing.etag());

    assertThat(updated.token()).isEqualTo("tok_renewed");
    assertThat(updated.lastFourDigits()).isEqualTo("4242");
    assertThat(updated.expiryYear()).isEqualTo(2031);
  }

  @Test
  @Requirement("KARTY-42")
  void replaceRequiresAnIfMatchEtag() {
    assertThatThrownBy(() -> service.replace(replacementRequest(), ACCOUNT_ID, null))
        .isInstanceOf(PaymentMethodPreconditionRequiredException.class);
    assertThatThrownBy(() -> service.replace(replacementRequest(), ACCOUNT_ID, ""))
        .isInstanceOf(PaymentMethodPreconditionRequiredException.class);
    assertThatThrownBy(() -> service.replace(replacementRequest(), ACCOUNT_ID, "   "))
        .isInstanceOf(PaymentMethodPreconditionRequiredException.class);

    verify(userAccountRepository, never()).lockById(any());
    verify(paymentPort, never()).tokenize(any());
    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void replaceAcceptsQuotedAndWeakIfMatchEtags() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
    when(paymentPort.tokenize(any()))
        .thenReturn(Optional.of(new CardTokenizationResult("tok_new", "Mastercard", "4444")));
    when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    assertThat(service.replace(replacementRequest(), ACCOUNT_ID, "\"" + existing.etag() + "\""))
        .isNotNull();
    assertThat(service.replace(replacementRequest(), ACCOUNT_ID, "W/\"" + existing.etag() + "\""))
        .isNotNull();
  }

  @Test
  @Requirement("KARTY-42")
  void replaceRejectsAStaleEtagWithoutTouchingTheCard() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));

    assertThatThrownBy(() -> service.replace(replacementRequest(), ACCOUNT_ID, "stale-etag"))
        .isInstanceOf(PaymentMethodPreconditionFailedException.class)
        .hasMessage("Your payment method has changed. Please refresh and try again.");

    verify(paymentPort, never()).tokenize(any());
    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void replaceRejectsWhenNoCardIsSaved() {
    stubLockedAccount();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.replace(replacementRequest(), ACCOUNT_ID, "any-etag"))
        .isInstanceOf(PaymentMethodPreconditionFailedException.class);

    verify(paymentPort, never()).tokenize(any());
    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void replacePreservesTheOriginalWhenDetailsAreInvalid() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
    var invalid = new PaymentMethodRequest("4242424242424241", 12, 2030, "123");

    assertThatThrownBy(() -> service.replace(invalid, ACCOUNT_ID, existing.etag()))
        .isInstanceOf(InvalidCardDetailsException.class)
        .hasMessage("Invalid card details");

    verify(paymentPort, never()).tokenize(any());
    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void replacePreservesTheOriginalWhenTheSimulatorRejectsTokenization() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
    when(paymentPort.tokenize(any())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.replace(replacementRequest(), ACCOUNT_ID, existing.etag()))
        .isInstanceOf(InvalidCardDetailsException.class);

    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void replacePreservesTheOriginalDuringAPaymentServiceOutage() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
    doThrow(new PaymentServiceUnavailableException()).when(paymentPort).tokenize(any());

    assertThatThrownBy(() -> service.replace(replacementRequest(), ACCOUNT_ID, existing.etag()))
        .isInstanceOf(PaymentServiceUnavailableException.class)
        .hasMessage("Payment service unavailable. Please try again later.");

    verify(repository, never()).save(any());
  }

  @Test
  @Requirement("KARTY-42")
  void replaceTranslatesAnOptimisticLockRaceIntoAPreconditionFailure() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
    when(paymentPort.tokenize(any()))
        .thenReturn(Optional.of(new CardTokenizationResult("tok_new", "Visa", "4242")));
    when(repository.save(any())).thenThrow(new PaymentMethodConflictException());

    assertThatThrownBy(() -> service.replace(replacementRequest(), ACCOUNT_ID, existing.etag()))
        .isInstanceOf(PaymentMethodPreconditionFailedException.class)
        .hasMessage("Your payment method has changed. Please refresh and try again.");
  }

  @Test
  @Requirement("KARTY-42")
  void deleteRequiresAnIfMatchEtag() {
    assertThatThrownBy(() -> service.delete(ACCOUNT_ID, null))
        .isInstanceOf(PaymentMethodPreconditionRequiredException.class);
    assertThatThrownBy(() -> service.delete(ACCOUNT_ID, ""))
        .isInstanceOf(PaymentMethodPreconditionRequiredException.class);
    assertThatThrownBy(() -> service.delete(ACCOUNT_ID, "   "))
        .isInstanceOf(PaymentMethodPreconditionRequiredException.class);

    verifyNoInteractions(userAccountRepository, repository, paymentPort);
  }

  @Test
  @Requirement("KARTY-42")
  void deleteLocksTheAccountThenRemovesTheCardAndReusableToken() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));

    service.delete(ACCOUNT_ID, existing.etag());

    var order = inOrder(userAccountRepository, repository, paymentPort);
    order.verify(userAccountRepository).lockById(ACCOUNT_ID);
    order.verify(repository).findByAccountId(ACCOUNT_ID);
    order.verify(repository).delete(existing);
    order.verify(paymentPort).removeToken(existing.token());
  }

  @Test
  @Requirement("KARTY-42")
  void deleteAllowsAnExpiredCardToBeRemoved() {
    stubLockedAccount();
    var expired = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(expired));

    service.delete(ACCOUNT_ID, expired.etag());

    verify(repository).delete(expired);
    verify(paymentPort).removeToken(expired.token());
  }

  @Test
  @Requirement("KARTY-42")
  void deleteAcceptsQuotedAndWeakIfMatchEtags() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));

    service.delete(ACCOUNT_ID, "\"" + existing.etag() + "\"");
    service.delete(ACCOUNT_ID, "W/\"" + existing.etag() + "\"");

    verify(repository, org.mockito.Mockito.times(2)).delete(existing);
  }

  @Test
  @Requirement("KARTY-42")
  void deleteRejectsAStaleEtagWithoutRemovingTheCardOrToken() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));

    assertThatThrownBy(() -> service.delete(ACCOUNT_ID, "stale-etag"))
        .isInstanceOf(PaymentMethodPreconditionFailedException.class)
        .hasMessage("Your payment method has changed. Please refresh and try again.");

    verify(repository, never()).delete(any());
    verify(paymentPort, never()).removeToken(any());
  }

  @Test
  @Requirement("KARTY-42")
  void deleteRejectsWhenNoCardIsSaved() {
    stubLockedAccount();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.delete(ACCOUNT_ID, "any-etag"))
        .isInstanceOf(PaymentMethodPreconditionFailedException.class)
        .hasMessage("Your payment method has changed. Please refresh and try again.");

    verify(repository, never()).delete(any());
    verify(paymentPort, never()).removeToken(any());
  }

  @Test
  @Requirement("KARTY-42")
  void deleteTranslatesAConcurrentConflictIntoAPreconditionFailure() {
    stubLockedAccount();
    var existing = existingMethod();
    when(repository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
    doThrow(new PaymentMethodConflictException()).when(repository).delete(existing);

    assertThatThrownBy(() -> service.delete(ACCOUNT_ID, existing.etag()))
        .isInstanceOf(PaymentMethodPreconditionFailedException.class)
        .hasMessage("Your payment method has changed. Please refresh and try again.");

    verify(paymentPort, never()).removeToken(any());
  }

  private PaymentMethodRequest validRequest() {
    return new PaymentMethodRequest("4242 4242 4242 4242", 12, 2030, "123");
  }

  private PaymentMethodRequest replacementRequest() {
    return new PaymentMethodRequest("5555 5555 5555 4444", 11, 2031, "456");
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
