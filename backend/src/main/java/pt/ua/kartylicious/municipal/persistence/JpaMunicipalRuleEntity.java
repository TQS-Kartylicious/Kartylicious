package pt.ua.kartylicious.municipal.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "municipal_rules")
class JpaMunicipalRuleEntity {
  @Id
  @Column(name = "rule_key", length = 64, nullable = false)
  private String key;

  @Column(name = "rule_value", nullable = false)
  private long value;

  protected JpaMunicipalRuleEntity() {
  }

  JpaMunicipalRuleEntity(String key, long value) {
    this.key = key;
    this.value = value;
  }

  String getKey() {
    return key;
  }

  long getValue() {
    return value;
  }

  void setValue(long value) {
    this.value = value;
  }
}
