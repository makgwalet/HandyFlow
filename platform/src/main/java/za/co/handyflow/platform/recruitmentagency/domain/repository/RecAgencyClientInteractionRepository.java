package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientInteraction;

import java.util.List;
import java.util.UUID;

public interface RecAgencyClientInteractionRepository extends JpaRepository<RecAgencyClientInteraction, UUID> {

    @Query("""
        SELECT i FROM RecAgencyClientInteraction i
        WHERE i.tenantId = :tenantId AND i.clientId = :clientId
        ORDER BY i.occurredAt DESC
    """)
    List<RecAgencyClientInteraction> findForClient(@Param("tenantId") UUID tenantId,
                                                   @Param("clientId") UUID clientId, Pageable pageable);
}
