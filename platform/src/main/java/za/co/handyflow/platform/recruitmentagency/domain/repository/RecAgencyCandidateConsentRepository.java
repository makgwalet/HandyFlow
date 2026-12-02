package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateConsent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyCandidateConsentRepository extends JpaRepository<RecAgencyCandidateConsent, UUID> {

    @Query("SELECT c FROM RecAgencyCandidateConsent c WHERE c.tenantId = :tenantId AND c.candidateId = :candidateId ORDER BY c.grantedOn DESC, c.createdAt DESC")
    List<RecAgencyCandidateConsent> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);

    @Query("SELECT c FROM RecAgencyCandidateConsent c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<RecAgencyCandidateConsent> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT c FROM RecAgencyCandidateConsent c WHERE c.tenantId = :tenantId")
    List<RecAgencyCandidateConsent> findAllForTenant(@Param("tenantId") UUID tenantId);
}
