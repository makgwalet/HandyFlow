package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreJobPortal;

import java.util.Optional;
import java.util.UUID;

public interface CreJobPortalRepository extends JpaRepository<CreJobPortal, UUID> {
    Optional<CreJobPortal> findByToken(String token);

    /** The job's working (not withdrawn) link, if it has one; it may be past its expiry. */
    Optional<CreJobPortal> findByJobIdAndRevokedAtIsNull(UUID jobId);
}
