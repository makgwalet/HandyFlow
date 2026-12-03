package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTempAssignment;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyTempAssignmentRepository extends JpaRepository<RecAgencyTempAssignment, UUID> {

    @Query("SELECT a FROM RecAgencyTempAssignment a WHERE a.tenantId = :tenantId AND (:status = '' OR a.status = :status) ORDER BY a.startDate DESC, a.createdAt DESC")
    List<RecAgencyTempAssignment> findForTenant(@Param("tenantId") UUID tenantId, @Param("status") String status);

    @Query("SELECT a FROM RecAgencyTempAssignment a WHERE a.tenantId = :tenantId AND a.id = :id")
    Optional<RecAgencyTempAssignment> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT a FROM RecAgencyTempAssignment a WHERE a.tenantId = :tenantId AND a.candidateId = :candidateId AND a.status = 'ACTIVE'")
    List<RecAgencyTempAssignment> findActiveForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);
}
