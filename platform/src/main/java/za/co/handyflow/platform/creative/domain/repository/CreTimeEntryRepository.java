package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreTimeEntry;

import java.util.List;
import java.util.UUID;

public interface CreTimeEntryRepository extends JpaRepository<CreTimeEntry, UUID> {
    List<CreTimeEntry> findByJobIdOrderByWorkDateDescCreatedAtDesc(UUID jobId);
}
