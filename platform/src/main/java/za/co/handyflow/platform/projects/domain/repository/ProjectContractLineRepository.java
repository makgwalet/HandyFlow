package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.ProjectContractLine;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectContractLineRepository extends JpaRepository<ProjectContractLine, UUID> {

    @Query("SELECT l FROM ProjectContractLine l WHERE l.tenantId = :tenantId AND l.projectId = :projectId ORDER BY l.lineNumber")
    List<ProjectContractLine> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);

    @Query("SELECT l FROM ProjectContractLine l WHERE l.tenantId = :tenantId AND l.id = :id")
    Optional<ProjectContractLine> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT COALESCE(MAX(l.lineNumber), 0) FROM ProjectContractLine l WHERE l.projectId = :projectId")
    int maxLineNumber(@Param("projectId") UUID projectId);
}
