package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyErasureRequest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyErasureRequestRepository extends JpaRepository<RecAgencyErasureRequest, UUID> {

    @Query("SELECT r FROM RecAgencyErasureRequest r WHERE r.tenantId = :tenantId ORDER BY r.requestedAt DESC")
    List<RecAgencyErasureRequest> findAllForTenant(@Param("tenantId") UUID tenantId);

    @Query("SELECT r FROM RecAgencyErasureRequest r WHERE r.tenantId = :tenantId AND r.id = :id")
    Optional<RecAgencyErasureRequest> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT r FROM RecAgencyErasureRequest r WHERE r.tenantId = :tenantId AND r.candidateId = :candidateId ORDER BY r.requestedAt DESC")
    List<RecAgencyErasureRequest> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);
}
