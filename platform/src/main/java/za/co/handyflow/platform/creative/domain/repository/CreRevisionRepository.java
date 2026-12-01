package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreRevision;

import java.util.List;
import java.util.UUID;

public interface CreRevisionRepository extends JpaRepository<CreRevision, UUID> {
    List<CreRevision> findByJobIdOrderByRoundNumberAsc(UUID jobId);
}
