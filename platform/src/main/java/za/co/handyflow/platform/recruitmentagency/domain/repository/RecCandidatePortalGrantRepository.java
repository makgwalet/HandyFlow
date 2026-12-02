package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecCandidatePortalGrant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecCandidatePortalGrantRepository extends JpaRepository<RecCandidatePortalGrant, UUID> {

    Optional<RecCandidatePortalGrant> findByInviteToken(String inviteToken);

    @Query("SELECT g FROM RecruitmentAgencyCandidatePortalGrant g WHERE g.tenantId = :tenantId AND g.candidateId = :candidateId ORDER BY g.invitedAt DESC")
    List<RecCandidatePortalGrant> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);

    @Query("SELECT g FROM RecruitmentAgencyCandidatePortalGrant g WHERE g.tenantId = :tenantId AND g.id = :id")
    Optional<RecCandidatePortalGrant> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT g FROM RecruitmentAgencyCandidatePortalGrant g WHERE g.portalUserId = :userId AND g.status = 'ACTIVE' ORDER BY g.acceptedAt")
    List<RecCandidatePortalGrant> findActiveForUser(@Param("userId") UUID userId);

    @Query("SELECT g FROM RecruitmentAgencyCandidatePortalGrant g WHERE g.id = :id AND g.portalUserId = :userId AND g.status = 'ACTIVE'")
    Optional<RecCandidatePortalGrant> findActiveByIdForUser(@Param("id") UUID id, @Param("userId") UUID userId);
}
