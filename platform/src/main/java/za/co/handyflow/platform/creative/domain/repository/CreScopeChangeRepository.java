package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreScopeChange;

import java.util.List;
import java.util.UUID;

public interface CreScopeChangeRepository extends JpaRepository<CreScopeChange, UUID> {
    List<CreScopeChange> findByJobIdOrderByCreatedAtDesc(UUID jobId);
}
