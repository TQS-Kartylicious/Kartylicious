package pt.ua.kartylicious.municipal;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "municipal.rules.sla-availability-target-percent=90")
@Testcontainers
class MunicipalSlaConfigurationIT {

  private static final String SLA_TARGET_RULE = "sla-availability-target-percent";

  @Container
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:16-alpine");

  @Autowired private MunicipalRulesService rules;
  @Autowired private JdbcTemplate jdbc;

  @DynamicPropertySource
  static void registerDatabaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
  }

  @Test
  @Requirement({"KARTY-45", "BR15"})
  void appliesTheConfiguredSlaAvailabilityTargetToThePersistedRule() {
    assertThat(rules.slaAvailabilityTargetPercent()).isEqualTo(90);
    assertThat(
            jdbc.queryForObject(
                "select rule_value from municipal_rules where rule_key = ?",
                Long.class,
                SLA_TARGET_RULE))
        .isEqualTo(90L);
  }
}
