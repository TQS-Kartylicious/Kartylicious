package pt.ua.kartylicious.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.kartylicious.bookings.port.DepositAuthorizationOutcome;

public final class SyntheticPaymentFixtures {
  private SyntheticPaymentFixtures() {}

  public static String saveApproved(JdbcTemplate jdbc, UUID accountId) {
    return save(jdbc, accountId, DepositAuthorizationOutcome.AUTHORIZED, 12, 2099);
  }

  public static String saveDeclined(JdbcTemplate jdbc, UUID accountId, DepositAuthorizationOutcome outcome) {
    return save(jdbc, accountId, outcome, 12, 2099);
  }

  public static String saveExpired(JdbcTemplate jdbc, UUID accountId) {
    return save(jdbc, accountId, DepositAuthorizationOutcome.AUTHORIZED, 1, 2020);
  }

  private static String save(
      JdbcTemplate jdbc, UUID accountId, DepositAuthorizationOutcome outcome, int expiryMonth, int expiryYear) {
    var id = UUID.randomUUID();
    var token = "tok_fixture_" + UUID.randomUUID();
    var now = Timestamp.from(Instant.now());
    jdbc.update(
        """
        insert into payment_methods
          (id, account_id, token, brand, last_four_digits, expiry_month, expiry_year,
           version, created_at, updated_at)
        values (?, ?, ?, 'Visa', '4242', ?, ?, 0, ?, ?)
        """,
        id, accountId, token, expiryMonth, expiryYear, now, now);
    jdbc.update(
        "insert into simulated_payment_tokens (token, outcome, created_at) values (?, ?, ?)",
        token, outcome.name(), now);
    return token;
  }

  public static void delete(JdbcTemplate jdbc, UUID accountId) {
    jdbc.update(
        "delete from simulated_payment_tokens where token in "
            + "(select token from payment_methods where account_id = ?)",
        accountId);
    jdbc.update("delete from payment_methods where account_id = ?", accountId);
  }
}
