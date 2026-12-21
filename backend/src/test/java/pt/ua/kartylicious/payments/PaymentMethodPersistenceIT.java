package pt.ua.kartylicious.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import app.getxray.xray.junit.customjunitxml.annotations.XrayTest;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pt.ua.kartylicious.bookings.persistence.SimulatedPaymentAdapter;
import pt.ua.kartylicious.bookings.port.CardDetails;
import pt.ua.kartylicious.bookings.port.DepositAuthorizationOutcome;
import pt.ua.kartylicious.bookings.port.PaymentPort;
import pt.ua.kartylicious.bookings.port.PaymentServiceUnavailableException;
import pt.ua.kartylicious.payments.port.PaymentMethodConflictException;
import pt.ua.kartylicious.payments.port.PaymentMethodRepository;
import pt.ua.kartylicious.registration.UserAccount;
import pt.ua.kartylicious.registration.UserRole;
import pt.ua.kartylicious.registration.port.UserAccountRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PaymentMethodPersistenceIT {
  private static final UUID END_USER =
      UUID.fromString("00000000-0000-0000-0000-000000000401");
  private static final UUID OTHER_USER =
      UUID.fromString("00000000-0000-0000-0000-000000000402");
  private static final UUID OPERATOR =
      UUID.fromString("00000000-0000-0000-0000-000000000403");
  private static final UUID ADMIN =
      UUID.fromString("00000000-0000-0000-0000-000000000404");

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine");

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private UserAccountRepository userAccountRepository;
  @Autowired private PaymentMethodRepository paymentMethodRepository;
  @MockitoSpyBean private PaymentPort paymentPort;
  private final TransactionTemplate transactions;

  @Autowired
  PaymentMethodPersistenceIT(TransactionTemplate transactions) {
    this.transactions = transactions;
  }

  @DynamicPropertySource
  static void registerDatabaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
  }

  @BeforeEach
  void resetPaymentMethods() {
    jdbcTemplate.update("delete from payment_settlements");
    jdbcTemplate.update("delete from payment_authorizations");
    jdbcTemplate.update("delete from simulated_payment_tokens");
    jdbcTemplate.update("delete from payment_methods");
    jdbcTemplate.update("delete from rides");
    jdbcTemplate.update("delete from bookings");
    jdbcTemplate.update("update karts set status = 'AVAILABLE', locked = true where id = 'K-101'");
    saveAccount(END_USER, "payment-end-user", UserRole.END_USER);
    saveAccount(OTHER_USER, "payment-other-user", UserRole.END_USER);
    saveAccount(OPERATOR, "payment-operator", UserRole.OPERATOR);
    saveAccount(ADMIN, "payment-admin", UserRole.ADMIN);
  }

  @Test
  @Requirement("KARTY-42")
  void getReturnsNoContentWhenTheAccountHasNoSavedCard() throws Exception {
    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isNoContent())
        .andExpect(header().string("Cache-Control", "no-store"));
  }

  @Test
  @Requirement("KARTY-42")
  void saveReturnsCreatedMaskedCardWithIdentityVersionEtagAndNoStore() throws Exception {
    var created =
        mockMvc
            .perform(
                post("/api/me/payment-method")
                    .header("Authorization", bearer(END_USER))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(cardJson("4242 4242 4242 4242", 12, 2030, "123")))
            .andExpect(status().isCreated())
            .andExpect(header().exists("ETag"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.brand").value("Visa"))
            .andExpect(jsonPath("$.lastFourDigits").value("4242"))
            .andExpect(jsonPath("$.expiryMonth").value(12))
            .andExpect(jsonPath("$.expiryYear").value(2030))
            .andExpect(jsonPath("$.expired").value(false))
            .andExpect(jsonPath("$.token").doesNotExist())
            .andExpect(jsonPath("$.number").doesNotExist())
            .andExpect(jsonPath("$.cvc").doesNotExist())
            .andReturn();

    var body = created.getResponse().getContentAsString();
    assertThat(body).doesNotContain("4242424242424242");
    assertThat(body).doesNotContain("\"123\"");
    assertThat(body).doesNotContain("tok_");

    var row =
        jdbcTemplate.queryForMap(
            "select id, version from payment_methods where account_id = ?", END_USER);
    var expectedEtag = "\"" + row.get("id") + "-" + row.get("version") + "\"";
    assertThat(created.getResponse().getHeader("ETag")).isEqualTo(expectedEtag);

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", expectedEtag))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.brand").value("Visa"))
        .andExpect(jsonPath("$.lastFourDigits").value("4242"))
        .andExpect(jsonPath("$.expiryMonth").value(12))
        .andExpect(jsonPath("$.expiryYear").value(2030))
        .andExpect(jsonPath("$.expired").value(false));
  }

  @Test
  @Requirement("KARTY-42")
  void duplicateCreationReturnsConflictAndKeepsOneCard() throws Exception {
    save(END_USER, "4242 4242 4242 4242", 12, 2030, "123").andExpect(status().isCreated());

    save(END_USER, "5555 5555 5555 4444", 12, 2030, "123")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("A payment method is already saved."));

    assertThat(count("payment_methods where account_id = '" + END_USER + "'")).isEqualTo(1);
    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastFourDigits").value("4242"));
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsUnauthenticatedAndNonEndUserAccess() throws Exception {
    mockMvc.perform(get("/api/me/payment-method")).andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            post("/api/me/payment-method")
                .contentType(MediaType.APPLICATION_JSON)
                .content(cardJson("4242424242424242", 12, 2030, "123")))
        .andExpect(status().isUnauthorized());

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(OPERATOR)))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(ADMIN)))
        .andExpect(status().isForbidden());
    save(OPERATOR, "4242 4242 4242 4242", 12, 2030, "123").andExpect(status().isForbidden());
    save(ADMIN, "4242 4242 4242 4242", 12, 2030, "123").andExpect(status().isForbidden());

    assertThat(count("payment_methods")).isZero();
  }

  @Test
  @Requirement("KARTY-42")
  void scopesPaymentMethodsToTheAuthenticatedAccount() throws Exception {
    save(END_USER, "4242 4242 4242 4242", 12, 2030, "123").andExpect(status().isCreated());
    save(OTHER_USER, "5555 5555 5555 4444", 11, 2031, "456").andExpect(status().isCreated());

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastFourDigits").value("4242"))
        .andExpect(jsonPath("$.brand").value("Visa"));
    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(OTHER_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastFourDigits").value("4444"))
        .andExpect(jsonPath("$.brand").value("Mastercard"));
    assertThat(count("payment_methods")).isEqualTo(2);
  }

  @Test
  @Requirement("KARTY-42")
  void persistsOnlyMaskedMetadataWithoutSensitiveColumnsOrValues() throws Exception {
    save(END_USER, "4242 4242 4242 4242", 12, 2030, "123").andExpect(status().isCreated());

    var columns =
        jdbcTemplate.queryForList(
            """
            select column_name from information_schema.columns
            where table_name = 'payment_methods'
            """,
            String.class);
    assertThat(columns)
        .contains("id", "account_id", "token", "brand", "last_four_digits", "expiry_month",
            "expiry_year", "version", "created_at", "updated_at")
        .doesNotContain("number", "card_number", "cvc", "cvv", "security_code");

    var row =
        jdbcTemplate.queryForMap("select * from payment_methods where account_id = ?", END_USER);
    assertThat(String.valueOf(row.get("brand"))).isEqualTo("Visa");
    assertThat(String.valueOf(row.get("last_four_digits"))).isEqualTo("4242");
    assertThat(String.valueOf(row.get("token"))).startsWith("tok_");
    assertThat(row.values().stream().map(String::valueOf).toList())
        .noneMatch(value -> value.contains("4242424242424242"));

    var committed =
        new JdbcTemplate(jdbcTemplate.getDataSource())
            .queryForMap("select brand, last_four_digits from payment_methods where account_id = ?",
                END_USER);
    assertThat(committed.get("brand")).isEqualTo("Visa");
    assertThat(committed.get("last_four_digits")).isEqualTo("4242");
  }

  @Test
  @Requirement("KARTY-42")
  void schemaLinksPaymentMethodsToAccountsWithAForeignKey() {
    var constraints =
        jdbcTemplate.queryForList(
            """
            select constraint_name from information_schema.table_constraints
            where table_name = 'payment_methods' and constraint_type = 'FOREIGN KEY'
            """,
            String.class);

    assertThat(constraints).contains("fk_payment_methods_account_id");
  }

  @Test
  @Requirement("KARTY-42")
  void schemaEnforcesOnePaymentMethodPerAccountWithAUniqueConstraint() {
    var constraints =
        jdbcTemplate.queryForList(
            """
            select tc.constraint_name
            from information_schema.table_constraints tc
            join information_schema.key_column_usage kcu
              on tc.constraint_name = kcu.constraint_name
             and tc.table_schema = kcu.table_schema
            where tc.table_name = 'payment_methods'
              and tc.constraint_type = 'UNIQUE'
              and kcu.column_name = 'account_id'
            """,
            String.class);

    assertThat(constraints).contains("uk_payment_methods_account_id");
  }

  @Test
  @Requirement("KARTY-42")
  void reportsTheExpiredIndicatorForACardPastItsExpiryMonth() throws Exception {
    var now = Timestamp.from(Instant.now());
    jdbcTemplate.update(
        """
        insert into payment_methods
          (id, account_id, token, brand, last_four_digits, expiry_month, expiry_year,
           version, created_at, updated_at)
        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        UUID.randomUUID(), END_USER, "tok_expired", "Visa", "4242", 1, 2020, 0L, now, now);

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.expired").value(true));
  }

  @Test
  @Requirement("KARTY-42")
  void rejectsInvalidAndSandboxRejectedCardsWithoutSaving() throws Exception {
    save(END_USER, "4242 4242 4242 4241", 12, 2030, "123")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));
    save(END_USER, "4000 0000 0000 0002", 12, 2030, "123")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));
    save(END_USER, "4242 4242 4242 4242", 12, 2020, "123")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));
    save(END_USER, "4242 4242 4242 4242", 13, 2030, "123")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));
    save(END_USER, "4242 4242 4242 4242", 12, 2030, "12")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));
    save(END_USER, "4111 1111 1111 1111", 12, 2030, "123")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));
    saveRaw(END_USER, "{}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));

    assertThat(count("payment_methods")).isZero();
    assertThat(count("simulated_payment_tokens")).isZero();
  }

  @Test
  @Requirement("KARTY-42")
  void paymentServiceOutageReturnsServiceUnavailableAndLeavesNoCard() throws Exception {
    doThrow(new PaymentServiceUnavailableException()).when(paymentPort).tokenize(any());
    try {
      save(END_USER, "4242 4242 4242 4242", 12, 2030, "123")
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.message")
              .value("Payment service unavailable. Please try again later."));

      assertThat(count("payment_methods")).isZero();
    } finally {
      doCallRealMethod().when(paymentPort).tokenize(any());
    }
  }

  @Test
  @Requirement("KARTY-42")
  void simulatorOutageReturnsServiceUnavailableAndLeavesNoCard() throws Exception {
    jdbcTemplate.execute(
        "alter table simulated_payment_tokens rename to simulated_payment_tokens_outage");
    try {
      save(END_USER, "4242 4242 4242 4242", 12, 2030, "123")
          .andExpect(status().isServiceUnavailable())
          .andExpect(
              jsonPath("$.message")
                  .value("Payment service unavailable. Please try again later."));

      assertThat(count("payment_methods")).isZero();
    } finally {
      jdbcTemplate.execute(
          "alter table simulated_payment_tokens_outage rename to simulated_payment_tokens");
    }
    assertThat(count("simulated_payment_tokens")).isZero();
  }

  @Test
  @Requirement("KARTY-42")
  void tokenizationRollsBackWhenPersistingTheCardFails() throws Exception {
    jdbcTemplate.execute(
        """
        create or replace function reject_payment_method_insert() returns trigger as $$
        begin
          raise unique_violation using message = 'forced payment method insert failure';
        end;
        $$ language plpgsql
        """);
    jdbcTemplate.execute(
        """
        create trigger reject_payment_method_insert
        before insert on payment_methods
        for each row execute function reject_payment_method_insert()
        """);
    try {
      save(END_USER, "4242 4242 4242 4242", 12, 2030, "123")
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.message").value("A payment method is already saved."));
    } finally {
      jdbcTemplate.execute(
          "drop trigger if exists reject_payment_method_insert on payment_methods");
      jdbcTemplate.execute("drop function if exists reject_payment_method_insert()");
    }

    assertThat(count("payment_methods")).isZero();
    assertThat(count("simulated_payment_tokens")).isZero();
  }

  @Test
  @Requirement("KARTY-42")
  void simulatedTokenizationRecognizesTheApprovedSuccessCatalogue() {
    assertThat(paymentPort.tokenize(new CardDetails("4242 4242 4242 4242", 12, 2030, "123")))
        .hasValueSatisfying(
            result -> {
              assertThat(result.brand()).isEqualTo("Visa");
              assertThat(result.lastFourDigits()).isEqualTo("4242");
              assertThat(result.token()).isNotBlank();
            });
    assertThat(paymentPort.tokenize(new CardDetails("5555555555554444", 12, 2030, "123")))
        .hasValueSatisfying(
            result -> {
              assertThat(result.brand()).isEqualTo("Mastercard");
              assertThat(result.lastFourDigits()).isEqualTo("4444");
            });
    assertThat(paymentPort.tokenize(new CardDetails("4000000000000002", 12, 2030, "123")))
        .isEmpty();
    assertThat(paymentPort.tokenize(new CardDetails("4111111111111111", 12, 2030, "123")))
        .isEmpty();
    assertThat(paymentPort.tokenize(new CardDetails("4242424242424241", 12, 2030, "123")))
        .isEmpty();
    assertThat(paymentPort.tokenize(new CardDetails("4242424242424242", 1, 2020, "123")))
        .isEmpty();
    assertThat(paymentPort.tokenize(new CardDetails("4242424242424242", 12, 2030, "12")))
        .isEmpty();
  }

  @Test
  @Requirement("KARTY-42")
  void savesDeclineCatalogueCardsWithTheirFutureOutcome() throws Exception {
    save(END_USER, "4000 0000 0000 9995", 12, 2030, "123")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.brand").value("Visa"))
        .andExpect(jsonPath("$.lastFourDigits").value("9995"));
    save(OTHER_USER, "4000 0000 0000 0051", 12, 2030, "123")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.lastFourDigits").value("0051"));

    var insufficientToken =
        jdbcTemplate.queryForObject(
            "select token from payment_methods where account_id = ?", String.class, END_USER);
    var declineToken =
        jdbcTemplate.queryForObject(
            "select token from payment_methods where account_id = ?", String.class, OTHER_USER);
    assertThat(jdbcTemplate.queryForObject(
            "select outcome from simulated_payment_tokens where token = ?",
            String.class,
            insufficientToken))
        .isEqualTo("INSUFFICIENT_FUNDS");
    assertThat(jdbcTemplate.queryForObject(
            "select outcome from simulated_payment_tokens where token = ?",
            String.class,
            declineToken))
        .isEqualTo("DECLINED");
  }

  @Test
  @Requirement("KARTY-42")
  void simulatedCataloguePreservesDistinctOutcomesAcrossRestarts() {
    var approved = paymentPort.tokenize(
        new CardDetails("4242 4242 4242 4242", 12, 2030, "123")).orElseThrow();
    var insufficientFunds = paymentPort.tokenize(
        new CardDetails("4000 0000 0000 9995", 12, 2030, "123")).orElseThrow();
    var genericDecline = paymentPort.tokenize(
        new CardDetails("4000 0000 0000 0051", 12, 2030, "123")).orElseThrow();

    var replacement =
        new SimulatedPaymentAdapter(
            new JdbcTemplate(jdbcTemplate.getDataSource()),
            Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC),
            "");

    assertThat(replacement.authorizeSecurityDeposit(
            END_USER, UUID.randomUUID(), approved.token()))
        .isEqualTo(DepositAuthorizationOutcome.AUTHORIZED);
    assertThat(replacement.authorizeSecurityDeposit(
            END_USER, UUID.randomUUID(), insufficientFunds.token()))
        .isEqualTo(DepositAuthorizationOutcome.INSUFFICIENT_FUNDS);
    assertThat(replacement.authorizeSecurityDeposit(
            END_USER, UUID.randomUUID(), genericDecline.token()))
        .isEqualTo(DepositAuthorizationOutcome.DECLINED);

    assertThat(count("payment_authorizations")).isEqualTo(1);
    assertThat(count("simulated_payment_tokens")).isEqualTo(3);
    var columns =
        jdbcTemplate.queryForList(
            """
            select column_name from information_schema.columns
            where table_name = 'simulated_payment_tokens'
            """,
            String.class);
    assertThat(columns)
        .contains("token", "outcome", "created_at")
        .doesNotContain("number", "card_number", "cvc", "cvv", "security_code");
    var rows = jdbcTemplate.queryForList("select * from simulated_payment_tokens");
    assertThat(rows.stream().flatMap(row -> row.values().stream()).map(String::valueOf).toList())
        .noneMatch(value -> value.contains("4242424242424242"))
        .noneMatch(value -> value.contains("4000000000009995"))
        .noneMatch(value -> value.contains("4000000000000051"));
  }

  @Test
  @Requirement("KARTY-42")
  void forcedUserDeclineOverridesAnApprovedTokenOutcome() {
    var approved = paymentPort.tokenize(
        new CardDetails("4242 4242 4242 4242", 12, 2030, "123")).orElseThrow();
    var declined =
        new SimulatedPaymentAdapter(
            new JdbcTemplate(jdbcTemplate.getDataSource()),
            Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC),
            END_USER.toString());

    assertThat(declined.authorizeSecurityDeposit(END_USER, UUID.randomUUID(), approved.token()))
        .isEqualTo(DepositAuthorizationOutcome.DECLINED);
    assertThat(count("payment_authorizations")).isZero();
  }

  @Test
  @Requirement("KARTY-42")
  void replaceReturnsOkWithRefreshedMetadataNewEtagAndNoStore() throws Exception {
    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var originalToken = tokenFor(END_USER);

    var result =
        replace(END_USER, originalEtag, "5555 5555 5555 4444", 11, 2031, "456")
            .andExpect(status().isOk())
            .andExpect(header().exists("ETag"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.brand").value("Mastercard"))
            .andExpect(jsonPath("$.lastFourDigits").value("4444"))
            .andExpect(jsonPath("$.expiryMonth").value(11))
            .andExpect(jsonPath("$.expiryYear").value(2031))
            .andExpect(jsonPath("$.expired").value(false))
            .andExpect(jsonPath("$.token").doesNotExist())
            .andExpect(jsonPath("$.number").doesNotExist())
            .andExpect(jsonPath("$.cvc").doesNotExist())
            .andReturn();

    var row =
        jdbcTemplate.queryForMap(
            "select id, version from payment_methods where account_id = ?", END_USER);
    var refreshedEtag = "\"" + row.get("id") + "-" + row.get("version") + "\"";
    assertThat(refreshedEtag).isNotEqualTo(originalEtag);
    assertThat(result.getResponse().getHeader("ETag")).isEqualTo(refreshedEtag);
    assertThat(count("payment_methods where account_id = '" + END_USER + "'")).isEqualTo(1);
    assertThat(tokenFor(END_USER)).isNotEqualTo(originalToken);

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", refreshedEtag))
        .andExpect(jsonPath("$.brand").value("Mastercard"))
        .andExpect(jsonPath("$.lastFourDigits").value("4444"));
  }

  @Test
  @Requirement("KARTY-42")
  void repositoryRejectsAStaleVersionThroughThePortContract() throws Exception {
    createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var existing = paymentMethodRepository.findByAccountId(END_USER).orElseThrow();
    var stale =
        new PaymentMethod(
            existing.id(),
            existing.accountId(),
            "tok_stale",
            "Visa",
            "9999",
            12,
            2030,
            existing.version() + 1,
            existing.createdAt(),
            existing.updatedAt());

    assertThatThrownBy(() -> paymentMethodRepository.save(stale))
        .isInstanceOf(PaymentMethodConflictException.class);

    assertThat(paymentMethodRepository.findByAccountId(END_USER).orElseThrow().lastFourDigits())
        .isEqualTo("4242");
  }

  @Test
  @Requirement("KARTY-42")
  void replaceRequiresIfMatchAndRejectsStaleEtags() throws Exception {
    replace(END_USER, null, "5555 5555 5555 4444", 11, 2031, "456")
        .andExpect(status().is(428));

    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    replace(END_USER, originalEtag, "5555 5555 5555 4444", 11, 2031, "456")
        .andExpect(status().isOk());

    replace(END_USER, originalEtag, "4242 4242 4242 4242", 12, 2030, "123")
        .andExpect(status().isPreconditionFailed())
        .andExpect(
            jsonPath("$.message")
                .value("Your payment method has changed. Please refresh and try again."));

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastFourDigits").value("4444"))
        .andExpect(jsonPath("$.brand").value("Mastercard"));
  }

  @Test
  @Requirement("KARTY-42")
  void replaceAllowsSameCardRenewal() throws Exception {
    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");

    var result =
        replace(END_USER, originalEtag, "4242 4242 4242 4242", 12, 2033, "321")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.brand").value("Visa"))
            .andExpect(jsonPath("$.lastFourDigits").value("4242"))
            .andExpect(jsonPath("$.expiryMonth").value(12))
            .andExpect(jsonPath("$.expiryYear").value(2033))
            .andReturn();

    assertThat(result.getResponse().getHeader("ETag")).isNotEqualTo(originalEtag);
    assertThat(count("payment_methods where account_id = '" + END_USER + "'")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-42")
  void replacePreservesTheOriginalCardWhenDetailsAreRejected() throws Exception {
    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var originalToken = tokenFor(END_USER);

    replace(END_USER, originalEtag, "4242 4242 4242 4241", 12, 2030, "123")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));
    replace(END_USER, originalEtag, "4000 0000 0000 0002", 12, 2030, "123")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));
    replace(END_USER, originalEtag, "4242 4242 4242 4242", 12, 2030, "12")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid card details"));

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.brand").value("Visa"))
        .andExpect(jsonPath("$.lastFourDigits").value("4242"));
    assertThat(tokenFor(END_USER)).isEqualTo(originalToken);
    assertThat(count("payment_methods")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-42")
  void replacePreservesTheOriginalCardDuringAPaymentServiceOutage() throws Exception {
    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var originalToken = tokenFor(END_USER);
    doThrow(new PaymentServiceUnavailableException()).when(paymentPort).tokenize(any());
    try {
      replace(END_USER, originalEtag, "5555 5555 5555 4444", 11, 2031, "456")
          .andExpect(status().isServiceUnavailable())
          .andExpect(
              jsonPath("$.message")
                  .value("Payment service unavailable. Please try again later."));

      mockMvc
          .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.brand").value("Visa"))
          .andExpect(jsonPath("$.lastFourDigits").value("4242"));
      assertThat(tokenFor(END_USER)).isEqualTo(originalToken);
    } finally {
      doCallRealMethod().when(paymentPort).tokenize(any());
    }
  }

  @Test
  @Requirement("KARTY-42")
  void replacePreservesTheOriginalCardWhenPersistingTheUpdateFails() throws Exception {
    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var originalToken = tokenFor(END_USER);
    jdbcTemplate.execute(
        """
        create or replace function reject_payment_method_update() returns trigger as $$
        begin
          raise exception 'forced payment method update failure';
        end;
        $$ language plpgsql
        """);
    jdbcTemplate.execute(
        """
        create trigger reject_payment_method_update
        before update on payment_methods
        for each row execute function reject_payment_method_update()
        """);
    try {
      replace(END_USER, originalEtag, "5555 5555 5555 4444", 11, 2031, "456")
          .andExpect(status().is5xxServerError());
    } finally {
      jdbcTemplate.execute(
          "drop trigger if exists reject_payment_method_update on payment_methods");
      jdbcTemplate.execute("drop function if exists reject_payment_method_update()");
    }

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.brand").value("Visa"))
        .andExpect(jsonPath("$.lastFourDigits").value("4242"));
    assertThat(tokenFor(END_USER)).isEqualTo(originalToken);
    assertThat(count("payment_methods")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-42")
  void replaceRejectsUnauthenticatedAndNonEndUserAccess() throws Exception {
    mockMvc
        .perform(
            put("/api/me/payment-method")
                .contentType(MediaType.APPLICATION_JSON)
                .header("If-Match", "\"any\"")
                .content(cardJson("5555555555554444", 11, 2031, "456")))
        .andExpect(status().isUnauthorized());

    replace(OPERATOR, "\"any\"", "5555 5555 5555 4444", 11, 2031, "456")
        .andExpect(status().isForbidden());
    replace(ADMIN, "\"any\"", "5555 5555 5555 4444", 11, 2031, "456")
        .andExpect(status().isForbidden());

    assertThat(count("payment_methods")).isZero();
  }

  @Test
  @Requirement("KARTY-42")
  void deleteReturnsNoContentRemovesTheCardAndTokenAndAllowsRecreation() throws Exception {
    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var originalToken = tokenFor(END_USER);

    mockMvc
        .perform(
            delete("/api/me/payment-method")
                .header("Authorization", bearer(END_USER))
                .header("If-Match", originalEtag))
        .andExpect(status().isNoContent())
        .andExpect(header().string("Cache-Control", "no-store"));

    assertThat(count("payment_methods")).isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from simulated_payment_tokens where token = ?",
                Integer.class,
                originalToken))
        .isZero();

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isNoContent());

    var recreated = createCard(END_USER, "5555 5555 5555 4444", 11, 2031, "456");
    assertThat(recreated).isNotEqualTo(originalEtag);
    assertThat(count("payment_methods")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-42")
  void deletePreservesAuthorizationAndSettlementRecordsAndAllowsLaterCapture() throws Exception {
    var etag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var token = tokenFor(END_USER);
    var settledOperation = UUID.randomUUID();
    var releasedOperation = UUID.randomUUID();
    var rideId = UUID.randomUUID();
    assertThat(paymentPort.authorizeSecurityDeposit(END_USER, settledOperation, token))
        .isEqualTo(DepositAuthorizationOutcome.AUTHORIZED);
    assertThat(paymentPort.authorizeSecurityDeposit(END_USER, releasedOperation, token))
        .isEqualTo(DepositAuthorizationOutcome.AUTHORIZED);

    deleteCard(END_USER, etag).andExpect(status().isNoContent());

    assertThat(count("payment_methods")).isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from simulated_payment_tokens where token = ?",
                Integer.class,
                token))
        .isZero();
    assertThat(paymentPort.captureFinalCharge(
            END_USER, settledOperation, rideId, new BigDecimal("7.00")))
        .isTrue();
    paymentPort.releaseSecurityDeposit(END_USER, releasedOperation);
    assertThat(jdbcTemplate.queryForObject(
            "select status from payment_authorizations where operation_id = ?",
            String.class,
            settledOperation))
        .isEqualTo("SETTLED");
    assertThat(jdbcTemplate.queryForObject(
            "select status from payment_authorizations where operation_id = ?",
            String.class,
            releasedOperation))
        .isEqualTo("RELEASED");
    assertThat(jdbcTemplate.queryForObject(
            "select amount from payment_settlements where ride_id = ?",
            BigDecimal.class,
            rideId))
        .isEqualByComparingTo("7.00");
  }

  @Test
  @Requirement("KARTY-42")
  void deleteIsAllowedDuringAnActiveReservationOrRideAndPreservesThem() throws Exception {
    var etag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var now = Timestamp.from(Instant.now());
    var bookingId = UUID.randomUUID();
    var rideId = UUID.randomUUID();
    jdbcTemplate.update(
        """
        insert into bookings (id, user_id, hub_id, kart_id, starts_at, ends_at, status)
        values (?, ?, 'central-square', 'K-101', ?, ?, 'ACTIVE')
        """,
        bookingId,
        END_USER,
        Timestamp.from(Instant.now().plusSeconds(60)),
        Timestamp.from(Instant.now().plusSeconds(3600)));
    jdbcTemplate.update(
        """
        insert into rides (id, user_id, hub_id, kart_id, started_at, status)
        values (?, ?, 'central-square', 'K-101', ?, 'ACTIVE')
        """,
        rideId,
        END_USER,
        now);

    deleteCard(END_USER, etag).andExpect(status().isNoContent());

    assertThat(count("payment_methods")).isZero();
    assertThat(count("bookings where id = '" + bookingId + "'")).isEqualTo(1);
    assertThat(count("rides where id = '" + rideId + "'")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-42")
  void deleteAllowsRemovingAnExpiredCard() throws Exception {
    var id = UUID.randomUUID();
    var now = Timestamp.from(Instant.now());
    jdbcTemplate.update(
        """
        insert into payment_methods
          (id, account_id, token, brand, last_four_digits, expiry_month, expiry_year,
           version, created_at, updated_at)
        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        id, END_USER, "tok_expired", "Visa", "4242", 1, 2020, 0L, now, now);
    jdbcTemplate.update(
        "insert into simulated_payment_tokens (token, outcome, created_at) values (?, ?, ?)",
        "tok_expired",
        "AUTHORIZED",
        now);
    var etag = "\"" + id + "-0\"";

    deleteCard(END_USER, etag).andExpect(status().isNoContent());

    assertThat(count("payment_methods")).isZero();
    assertThat(count("simulated_payment_tokens")).isZero();
  }

  @Test
  @Requirement("KARTY-42")
  void deleteRequiresIfMatchAndRejectsStaleEtags() throws Exception {
    deleteCard(END_USER, null)
        .andExpect(status().is(428))
        .andExpect(jsonPath("$.message").value("An If-Match header is required."));

    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    replace(END_USER, originalEtag, "5555 5555 5555 4444", 11, 2031, "456")
        .andExpect(status().isOk());

    deleteCard(END_USER, originalEtag)
        .andExpect(status().isPreconditionFailed())
        .andExpect(
            jsonPath("$.message")
                .value("Your payment method has changed. Please refresh and try again."));

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastFourDigits").value("4444"));

    deleteCard(END_USER, originalEtag).andExpect(status().isPreconditionFailed());
    assertThat(count("payment_methods")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-42")
  void deleteRejectsAStaleEtagAfterDeleteAndRecreate() throws Exception {
    var originalEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    deleteCard(END_USER, originalEtag).andExpect(status().isNoContent());

    var recreatedEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");

    deleteCard(END_USER, originalEtag)
        .andExpect(status().isPreconditionFailed())
        .andExpect(
            jsonPath("$.message")
                .value("Your payment method has changed. Please refresh and try again."));

    mockMvc
        .perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastFourDigits").value("4242"));

    deleteCard(END_USER, recreatedEtag).andExpect(status().isNoContent());
    assertThat(count("payment_methods")).isZero();
  }

  @Test
  @Requirement("KARTY-42")
  void deleteRejectsUnauthenticatedAndNonEndUserAccess() throws Exception {
    var etag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");

    mockMvc
        .perform(delete("/api/me/payment-method").header("If-Match", etag))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            delete("/api/me/payment-method")
                .header("Authorization", bearer(OPERATOR))
                .header("If-Match", etag))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            delete("/api/me/payment-method")
                .header("Authorization", bearer(ADMIN))
                .header("If-Match", etag))
        .andExpect(status().isForbidden());

    assertThat(count("payment_methods")).isEqualTo(1);
    assertThat(tokenFor(END_USER)).startsWith("tok_");
  }

  @Test
  @Requirement("KARTY-42")
  void deleteScopesAccessToTheAuthenticatedAccount() throws Exception {
    var endUserEtag = createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var otherUserEtag = createCard(OTHER_USER, "5555 5555 5555 4444", 11, 2031, "456");

    deleteCard(OTHER_USER, endUserEtag).andExpect(status().isPreconditionFailed());

    assertThat(count("payment_methods")).isEqualTo(2);
    assertThat(count("payment_methods where account_id = '" + END_USER + "'")).isEqualTo(1);
    assertThat(count("payment_methods where account_id = '" + OTHER_USER + "'")).isEqualTo(1);

    deleteCard(OTHER_USER, otherUserEtag).andExpect(status().isNoContent());
    assertThat(count("payment_methods where account_id = '" + OTHER_USER + "'")).isZero();
    assertThat(count("payment_methods where account_id = '" + END_USER + "'")).isEqualTo(1);
  }

  @Test
  @Requirement("KARTY-42")
  void repositoryRejectsAStaleVersionOnDeleteThroughThePortContract() throws Exception {
    createCard(END_USER, "4242 4242 4242 4242", 12, 2030, "123");
    var existing = paymentMethodRepository.findByAccountId(END_USER).orElseThrow();
    var stale =
        new PaymentMethod(
            existing.id(),
            existing.accountId(),
            existing.token(),
            existing.brand(),
            existing.lastFourDigits(),
            existing.expiryMonth(),
            existing.expiryYear(),
            existing.version() + 1,
            existing.createdAt(),
            existing.updatedAt());

    assertThatThrownBy(() -> paymentMethodRepository.delete(stale))
        .isInstanceOf(PaymentMethodConflictException.class);

    assertThat(paymentMethodRepository.findByAccountId(END_USER)).isPresent();
  }

  @Test
  @Requirement("KARTY-42")
  @XrayTest(summary = "KARTY-42: Concurrent creation stores only the first card")
  void concurrentCreationKeepsOnlyTheFirstCard() throws Exception {
    race(
            () ->
                save(END_USER, "4242424242424242", 12, 2030, "123")
                    .andExpect(status().isCreated()),
            () -> save(END_USER, "5555555555554444", 11, 2031, "456"))
        .andExpect(status().isConflict());
    assertOnlyCard("4242");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  @Requirement("KARTY-42")
  @XrayTest(summary = "KARTY-42: Concurrent updates reject stale mutations")
  void concurrentUpdateRejectsStaleRemovalOrReplacement(boolean remove) throws Exception {
    var tag = createCard(END_USER, "4242424242424242", 12, 2030, "123");
    race(
            () ->
                replace(END_USER, tag, "5555555555554444", 11, 2031, "456")
                    .andExpect(status().isOk()),
            () -> remove ? deleteCard(END_USER, tag)
                : replace(END_USER, tag, "4242424242424242", 12, 2032, "123"))
        .andExpect(status().isPreconditionFailed())
        .andExpect(jsonPath("$.message")
            .value("Your payment method has changed. Please refresh and try again."));
    assertOnlyCard("4444");
  }

  @ParameterizedTest
  @EnumSource(RentalType.class)
  @Requirement("KARTY-42")
  @XrayTest(summary = "KARTY-42: Removal first blocks a concurrent rental")
  void removalFirstBlocksConcurrentRentalWithoutLeavingAHold(RentalType rental) throws Exception {
    var tag = createCard(END_USER, "4242424242424242", 12, 2030, "123");
    race(() -> deleteCard(END_USER, tag).andExpect(status().isNoContent()), () -> rent(rental))
        .andExpect(status().isPaymentRequired())
        .andExpect(jsonPath("$.code").value("PAYMENT_METHOD_MISSING"))
        .andExpect(jsonPath("$.message").value("Add a payment method first."));
    assertNoRental();
    assertThat(count("payment_methods")).isZero();
  }

  @ParameterizedTest
  @EnumSource(RentalType.class)
  @Requirement("KARTY-42")
  @XrayTest(summary = "KARTY-42: Rental first settles its original hold")
  void rentalFirstSettlesOriginalHoldAfterConcurrentRemoval(RentalType rental) throws Exception {
    var tag = createCard(END_USER, "4242424242424242", 12, 2030, "123");
    race(() -> rent(rental).andExpect(status().isOk()), () -> deleteCard(END_USER, tag))
        .andExpect(status().isNoContent());
    assertThat(count("payment_methods")).isZero();
    var hold = jdbcTemplate.queryForObject(
        "select operation_id from payment_authorizations where status = 'AUTHORIZED'", UUID.class);
    if (rental.requiresPickup()) {
      jdbcTemplate.update(
          "update bookings set starts_at = now() - interval '1 minute' where id = ?", hold);
      postRental(RentalType.IMMEDIATE_RIDE, "\"bookingId\":\"" + hold + "\",")
          .andExpect(status().isOk());
    }
    var ride = jdbcTemplate.queryForObject("select id from rides", UUID.class);
    jdbcTemplate.update("""
        update karts set telemetry_hub_id = 'central-square', telemetry_recorded_at = now()
        where id = 'K-101'
        """);
    mockMvc.perform(patch("/api/rides/{id}", ride).header("Authorization", bearer(END_USER))
            .contentType(MediaType.APPLICATION_JSON).content("{\"hubId\":\"central-square\"}"))
        .andExpect(status().isOk());
    assertThat(count("payment_authorizations")).isOne();
    assertThat(jdbcTemplate.queryForObject(
        "select authorization_id from payment_settlements where ride_id = ?", UUID.class, ride))
        .isEqualTo(hold);
  }

  @ParameterizedTest
  @EnumSource(RentalType.class)
  @Requirement("KARTY-42")
  @XrayTest(summary = "KARTY-42: Rental rollback restores availability and card")
  void rollbackAfterAuthorizationRestoresAvailabilityAndCard(RentalType rental) throws Exception {
    createCard(END_USER, "4242424242424242", 12, 2030, "123");
    transactions.executeWithoutResult(tx -> {
      try {
        rent(rental).andExpect(status().isOk());
      } catch (Exception failure) {
        throw new AssertionError(failure);
      }
      assertThat(count("payment_authorizations")).isOne();
      tx.setRollbackOnly();
    });
    assertNoRental();
    assertOnlyCard("4242");
  }

  private void assertNoRental() {
    assertThat(count("bookings")).isZero();
    assertThat(count("rides")).isZero();
    assertThat(count("payment_authorizations")).isZero();
    assertThat(count("karts where id = 'K-101' and status = 'AVAILABLE'")).isOne();
  }

  private ResultActions rent(RentalType rental) throws Exception {
    var start = Instant.now().plusSeconds(3600);
    return postRental(rental, rental.requiresPickup()
        ? "\"startsAt\":\"%s\",\"endsAt\":\"%s\",".formatted(start, start.plusSeconds(1800)) : "");
  }

  private ResultActions postRental(RentalType rental, String fields) throws Exception {
    return mockMvc.perform(post("/api/" + rental.endpoint())
        .header("Authorization", bearer(END_USER))
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
            {%s"hubId":"central-square","kartId":"K-101"}
            """.formatted(fields)));
  }

  private enum RentalType {
    BOOKING("bookings", true),
    IMMEDIATE_RIDE("rides", false);

    private final String endpoint;
    private final boolean requiresPickup;

    RentalType(String endpoint, boolean requiresPickup) {
      this.endpoint = endpoint;
      this.requiresPickup = requiresPickup;
    }

    private String endpoint() {
      return endpoint;
    }

    private boolean requiresPickup() {
      return requiresPickup;
    }
  }

  private void assertOnlyCard(String digits) throws Exception {
    mockMvc.perform(get("/api/me/payment-method").header("Authorization", bearer(END_USER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastFourDigits").value(digits));
    assertThat(count("payment_methods")).isOne();
    assertThat(count("simulated_payment_tokens")).isOne();
  }

  // Hold the winner's transaction open until PostgreSQL confirms the other request is blocked.
  private ResultActions race(Callable<ResultActions> first, Callable<ResultActions> second)
      throws Exception {
    try (var worker = Executors.newSingleThreadExecutor()) {
      var pending = transactions.execute(tx -> {
        try {
          first.call();
        } catch (Exception failure) {
          throw new AssertionError(failure);
        }
        var result = worker.submit(second);
        await().pollInSameThread().until(() -> jdbcTemplate.queryForObject("""
            select exists (select from pg_stat_activity
              where pg_backend_pid() = any(pg_blocking_pids(pid)))
            """, Boolean.class));
        return result;
      });
      return pending.get(10, TimeUnit.SECONDS);
    }
  }

  private ResultActions deleteCard(UUID userId, String etag) throws Exception {
    var request =
        delete("/api/me/payment-method").header("Authorization", bearer(userId));
    if (etag != null) {
      request.header("If-Match", etag);
    }
    return mockMvc.perform(request);
  }

  private String createCard(UUID userId, String number, int month, int year, String cvc)
      throws Exception {
    return save(userId, number, month, year, cvc)
        .andExpect(status().isCreated())
        .andReturn()
        .getResponse()
        .getHeader("ETag");
  }

  private ResultActions replace(
      UUID userId, String etag, String number, int month, int year, String cvc) throws Exception {
    var request =
        put("/api/me/payment-method")
            .header("Authorization", bearer(userId))
            .contentType(MediaType.APPLICATION_JSON)
            .content(cardJson(number, month, year, cvc));
    if (etag != null) {
      request.header("If-Match", etag);
    }
    return mockMvc.perform(request);
  }

  private String tokenFor(UUID userId) {
    return jdbcTemplate.queryForObject(
        "select token from payment_methods where account_id = ?", String.class, userId);
  }

  private ResultActions saveRaw(UUID userId, String json) throws Exception {
    return mockMvc.perform(
        post("/api/me/payment-method")
            .header("Authorization", bearer(userId))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  private ResultActions save(
      UUID userId, String number, int month, int year, String cvc) throws Exception {
    return mockMvc.perform(
        post("/api/me/payment-method")
            .header("Authorization", bearer(userId))
            .contentType(MediaType.APPLICATION_JSON)
            .content(cardJson(number, month, year, cvc)));
  }

  private String cardJson(String number, int month, int year, String cvc) {
    return """
        {"number":"%s","expiryMonth":%d,"expiryYear":%d,"cvc":"%s"}
        """
        .formatted(number, month, year, cvc);
  }

  private void saveAccount(UUID id, String name, UserRole role) {
    userAccountRepository.save(
        new UserAccount(id, name, name + "@example.com", "not-used", role));
  }

  private String bearer(UUID userId) {
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("kartylicious-test")
            .subject(userId.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(300))
            .build();
    var token = jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    return "Bearer " + token;
  }

  private int count(String tableExpression) {
    return jdbcTemplate.queryForObject("select count(*) from " + tableExpression, Integer.class);
  }
}
