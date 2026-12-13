package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SubcontractPackage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubcontractPackageRepository extends JpaRepository<SubcontractPackage, UUID> {

    @Query("SELECT p FROM SubcontractPackage p WHERE p.tenantId = :tenantId AND p.projectId = :projectId ORDER BY p.packageNumber")
    List<SubcontractPackage> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);

    @Query("SELECT p FROM SubcontractPackage p WHERE p.tenantId = :tenantId AND p.id = :id")
    Optional<SubcontractPackage> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT COALESCE(MAX(p.packageNumber), 0) FROM SubcontractPackage p WHERE p.projectId = :projectId")
    int maxNumber(@Param("projectId") UUID projectId);
}
