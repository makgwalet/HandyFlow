package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientFeedback;

import java.util.List;
import java.util.UUID;

public interface RecAgencyClientFeedbackRepository extends JpaRepository<RecAgencyClientFeedback, UUID> {

    @Query("SELECT f FROM RecAgencyClientFeedback f WHERE f.tenantId = :tenantId AND f.candidateId = :candidateId ORDER BY f.createdAt DESC")
    List<RecAgencyClientFeedback> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);

    @Query("SELECT f FROM RecAgencyClientFeedback f WHERE f.tenantId = :tenantId AND f.clientId = :clientId ORDER BY f.createdAt DESC")
    List<RecAgencyClientFeedback> findForClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);
}
