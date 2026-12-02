package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyApplication;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyApplicationRepository extends JpaRepository<RecAgencyApplication, UUID> {

    @Query("SELECT a FROM RecAgencyApplication a WHERE a.tenantId = :tenantId AND a.requisitionId = :requisitionId ORDER BY a.createdAt DESC")
    List<RecAgencyApplication> findForRequisition(@Param("tenantId") UUID tenantId, @Param("requisitionId") UUID requisitionId);

    @Query("SELECT a FROM RecAgencyApplication a WHERE a.tenantId = :tenantId AND a.candidateId = :candidateId ORDER BY a.createdAt DESC")
    List<RecAgencyApplication> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);

    @Query("SELECT a FROM RecAgencyApplication a WHERE a.tenantId = :tenantId AND a.id = :id")
    Optional<RecAgencyApplication> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    boolean existsByRequisitionIdAndCandidateId(UUID requisitionId, UUID candidateId);

    @Query("SELECT a FROM RecAgencyApplication a WHERE a.tenantId = :tenantId ORDER BY a.createdAt DESC")
    List<RecAgencyApplication> findAllForTenant(@Param("tenantId") UUID tenantId);
}
