package pt.ua.kartylicious.municipal.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SpringDataMunicipalRuleRepository extends JpaRepository<JpaMunicipalRuleEntity, String> {
  @Query("select rule.value from JpaMunicipalRuleEntity rule where rule.key = :key")
  Optional<Long> findValueByKey(@Param("key") String key);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select rule from JpaMunicipalRuleEntity rule where rule.key = :key")
  Optional<JpaMunicipalRuleEntity> lockByKey(@Param("key") String key);
}
