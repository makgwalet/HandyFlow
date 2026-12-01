package za.co.handyflow.platform.compliancetender.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.compliancetender.domain.model.TenderSubmission;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenderSubmissionRepository extends JpaRepository<TenderSubmission, UUID> {

    @Query("SELECT s FROM TenderSubmission s WHERE s.tenantId.value = :#{#tenantId.value} AND s.tenderId = :tenderId ORDER BY s.submittedAt DESC, s.createdAt DESC")
    List<TenderSubmission> findByTender(@Param("tenantId") TenantId tenantId, @Param("tenderId") UUID tenderId);

    @Query("SELECT s FROM TenderSubmission s WHERE s.tenantId.value = :#{#tenantId.value} AND s.id = :id")
    Optional<TenderSubmission> findByIdForTenant(@Param("tenantId") TenantId tenantId, @Param("id") UUID id);
}
