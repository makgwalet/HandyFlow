package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.ProjectClaim;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectClaimRepository extends JpaRepository<ProjectClaim, UUID> {

    @Query("SELECT c FROM ProjectClaim c WHERE c.tenantId = :tenantId AND c.projectId = :projectId ORDER BY c.claimNumber DESC")
    List<ProjectClaim> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);

    @Query("SELECT c FROM ProjectClaim c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<ProjectClaim> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT COALESCE(MAX(c.claimNumber), 0) FROM ProjectClaim c WHERE c.projectId = :projectId")
    int maxClaimNumber(@Param("projectId") UUID projectId);
}
