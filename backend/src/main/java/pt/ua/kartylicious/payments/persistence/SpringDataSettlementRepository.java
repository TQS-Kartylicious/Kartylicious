package pt.ua.kartylicious.payments.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.kartylicious.payments.SettlementStatus;

interface SpringDataSettlementRepository extends JpaRepository<SettlementEntity, UUID> {

  List<SettlementEntity> findByStatusInOrderByCreatedAt(
      List<SettlementStatus> statuses, Pageable pageable);
}
