package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreFreelancer;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreFreelancerRepository extends JpaRepository<CreFreelancer, UUID> {
    List<CreFreelancer> findByJobIdOrderByCreatedAtAsc(UUID jobId);

    Optional<CreFreelancer> findByIdAndJobIdAndTenantId(UUID id, UUID jobId, TenantId tenantId);

    long countByJobId(UUID jobId);
}
