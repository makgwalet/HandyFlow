package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreMilestone;

import java.util.List;
import java.util.UUID;

public interface CreMilestoneRepository extends JpaRepository<CreMilestone, UUID> {
    List<CreMilestone> findByJobIdOrderBySortOrderAscCreatedAtAsc(UUID jobId);
}
