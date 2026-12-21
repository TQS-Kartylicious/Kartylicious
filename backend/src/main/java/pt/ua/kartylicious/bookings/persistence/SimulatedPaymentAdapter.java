package pt.ua.kartylicious.bookings.persistence;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.kartylicious.bookings.persistence.PaymentAuthorizationEntity.Status;
import pt.ua.kartylicious.bookings.port.CardDetails;
import pt.ua.kartylicious.bookings.port.CardTokenizationResult;
import pt.ua.kartylicious.bookings.port.DepositAuthorizationOutcome;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentServiceUnavailableException;

/** Simulates deposit holds and fare capture in the same database as bookings and rides. */
@Repository
@Transactional
public class SimulatedPaymentAdapter implements PaymentPort {
  private static final BigDecimal MAXIMUM_STORED_AMOUNT = new BigDecimal("9999999999.99");
  private static final Map<String, DepositAuthorizationOutcome> CATALOGUE =
      Map.of(
          "4242424242424242", DepositAuthorizationOutcome.AUTHORIZED,
          "5555555555554444", DepositAuthorizationOutcome.AUTHORIZED,
          "4000000000009995", DepositAuthorizationOutcome.INSUFFICIENT_FUNDS,
          "4000000000000051", DepositAuthorizationOutcome.DECLINED);

  private final JdbcTemplate jdbc;
  private final Clock clock;
  private final UUID declineUserId;

  public SimulatedPaymentAdapter(
      JdbcTemplate jdbc, Clock clock, @Value("${payment.simulated.decline-user-id:}") String decline) {
    this.jdbc = jdbc;
    this.clock = clock;
    this.declineUserId = decline.isBlank() ? null : UUID.fromString(decline);
  }

  @Override
  public Optional<CardTokenizationResult> tokenize(CardDetails details) {
    if (details == null) {
      return Optional.empty();
    }
    var digits = details.digits();
    var outcome = CATALOGUE.get(digits);
    if (outcome == null || !hasValidDetails(details)) {
      return Optional.empty();
    }
    var token = "tok_" + UUID.randomUUID();
    try {
      jdbc.update(
          "insert into simulated_payment_tokens (token, outcome, created_at) values (?, ?, ?)",
          token,
          outcome.name(),
          Timestamp.from(clock.instant()));
    } catch (DataAccessException exception) {
      throw new PaymentServiceUnavailableException(exception);
    }
    return Optional.of(
        new CardTokenizationResult(
            token,
            brandFor(digits),
            digits.substring(digits.length() - 4)));
  }

  @Override
  public void removeToken(String paymentToken) {
    if (paymentToken == null) {
      return;
    }
    try {
      jdbc.update("delete from simulated_payment_tokens where token = ?", paymentToken);
    } catch (DataAccessException exception) {
      throw new PaymentServiceUnavailableException(exception);
    }
  }

  private boolean hasValidDetails(CardDetails details) {
    var month = details.expiryMonth();
    var year = details.expiryYear();
    if (month == null || month < 1 || month > 12 || year == null || year < 1000 || year > 9999) {
      return false;
    }
    var currentMonth = YearMonth.now(clock.withZone(ZoneOffset.UTC));
    if (YearMonth.of(year, month).isBefore(currentMonth)) {
      return false;
    }
    var cvc = details.cvc();
    return cvc != null && cvc.matches("[0-9]{3,4}");
  }

  private String brandFor(String digits) {
    return digits.startsWith("5") ? "Mastercard" : "Visa";
  }

  @Override
  public boolean authorizeSecurityDeposit(UUID userId, UUID operationId) {
    if (userId == null || operationId == null) {
      return false;
    }
    if (!userId.equals(declineUserId)) {
      insertAuthorization(userId, operationId);
    }
    return hasAuthorizedDeposit(userId, operationId);
  }

  @Override
  public DepositAuthorizationOutcome authorizeSecurityDeposit(
      UUID userId, UUID operationId, String paymentToken) {
    if (userId == null || operationId == null || paymentToken == null) {
      return DepositAuthorizationOutcome.DECLINED;
    }
    if (userId.equals(declineUserId)) {
      return DepositAuthorizationOutcome.DECLINED;
    }
    var outcome = tokenOutcome(paymentToken);
    if (!outcome.authorized()) {
      return outcome;
    }
    insertAuthorization(userId, operationId);
    return hasAuthorizedDeposit(userId, operationId)
        ? DepositAuthorizationOutcome.AUTHORIZED
        : DepositAuthorizationOutcome.DECLINED;
  }

  private void insertAuthorization(UUID userId, UUID operationId) {
    var now = Timestamp.from(clock.instant());
    try {
      jdbc.update(
          """
          insert into payment_authorizations (operation_id, user_id, status, created_at, updated_at)
          values (?, ?, 'AUTHORIZED', ?, ?) on conflict (operation_id) do nothing
          """,
          operationId, userId, now, now);
    } catch (DataAccessException exception) {
      throw new PaymentServiceUnavailableException(exception);
    }
  }

  private DepositAuthorizationOutcome tokenOutcome(String paymentToken) {
    try {
      var outcomes =
          jdbc.queryForList(
              "select outcome from simulated_payment_tokens where token = ?",
              String.class,
              paymentToken);
      if (outcomes.isEmpty()) {
        return DepositAuthorizationOutcome.DECLINED;
      }
      return DepositAuthorizationOutcome.valueOf(outcomes.getFirst());
    } catch (DataAccessException exception) {
      throw new PaymentServiceUnavailableException(exception);
    }
  }

  @Override
  @Transactional(readOnly = true)
  public boolean hasAuthorizedDeposit(UUID userId, UUID operationId) {
    return Boolean.TRUE.equals(jdbc.queryForObject(
        """
        select exists (select 1 from payment_authorizations
          where operation_id = ? and user_id = ? and status = 'AUTHORIZED')
        """,
        Boolean.class, operationId, userId));
  }

  @Override
  public void releaseSecurityDeposit(UUID userId, UUID operationId) {
    jdbc.update(
        """
        update payment_authorizations set status = 'RELEASED', updated_at = ?
        where operation_id = ? and user_id = ? and status = 'AUTHORIZED'
        """,
        Timestamp.from(clock.instant()), operationId, userId);
  }

  @Override
  public boolean captureFinalCharge(
      UUID userId, UUID authorizationId, UUID rideId, BigDecimal amount) {
    if (userId == null || authorizationId == null || rideId == null || amount == null
        || amount.signum() < 0 || amount.compareTo(MAXIMUM_STORED_AMOUNT) > 0) {
      return false;
    }
    BigDecimal cents;
    try {
      cents = amount.setScale(2, RoundingMode.UNNECESSARY);
    } catch (ArithmeticException exception) {
      return false;
    }

    var statuses = jdbc.queryForList(
        """
        select status from payment_authorizations
        where operation_id = ? and user_id = ? for update
        """,
        String.class, authorizationId, userId);
    if (statuses.isEmpty() || Status.RELEASED.name().equals(statuses.getFirst())) {
      return false;
    }
    if (Status.SETTLED.name().equals(statuses.getFirst())) {
      return Boolean.TRUE.equals(jdbc.queryForObject(
          """
          select exists (select 1 from payment_settlements
            where ride_id = ? and authorization_id = ? and amount = ?)
          """,
          Boolean.class, rideId, authorizationId, cents));
    }

    var now = Timestamp.from(clock.instant());
    // The unique ride and authorization keys protect even concurrent attempts with different holds.
    if (jdbc.update(
        """
        insert into payment_settlements (ride_id, authorization_id, amount, settled_at)
        values (?, ?, ?, ?) on conflict do nothing
        """,
        rideId, authorizationId, cents, now) == 0) {
      return false;
    }
    jdbc.update(
        "update payment_authorizations set status = 'SETTLED', updated_at = ? where operation_id = ?",
        now, authorizationId);
    return true;
  }
}
