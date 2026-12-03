package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyAssessment;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyAssessmentRepository extends JpaRepository<RecAgencyAssessment, UUID> {

    @Query("SELECT a FROM RecAgencyAssessment a WHERE a.tenantId = :tenantId AND a.candidateId = :candidateId ORDER BY a.assessedOn DESC, a.createdAt DESC")
    List<RecAgencyAssessment> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);

    @Query("SELECT a FROM RecAgencyAssessment a WHERE a.tenantId = :tenantId AND a.id = :id")
    Optional<RecAgencyAssessment> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
