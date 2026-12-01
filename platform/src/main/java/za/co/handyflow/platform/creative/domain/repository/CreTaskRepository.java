package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreTask;

import java.util.List;
import java.util.UUID;

public interface CreTaskRepository extends JpaRepository<CreTask, UUID> {
    List<CreTask> findByJobIdOrderBySortOrderAscCreatedAtAsc(UUID jobId);
}
