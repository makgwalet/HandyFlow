package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreJobCost;

import java.util.List;
import java.util.UUID;

public interface CreJobCostRepository extends JpaRepository<CreJobCost, UUID> {
    List<CreJobCost> findByJobIdOrderByCostDateDescCreatedAtDesc(UUID jobId);
}
