package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientContact;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyClientContactRepository extends JpaRepository<RecAgencyClientContact, UUID> {

    @Query("""
        SELECT c FROM RecAgencyClientContact c
        WHERE c.tenantId = :tenantId AND c.clientId = :clientId AND c.deletedAt IS NULL
        ORDER BY c.mainContact DESC, c.fullName ASC
    """)
    List<RecAgencyClientContact> findForClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);

    @Query("""
        SELECT c FROM RecAgencyClientContact c
        WHERE c.tenantId = :tenantId AND c.clientId = :clientId AND c.id = :id AND c.deletedAt IS NULL
    """)
    Optional<RecAgencyClientContact> findForClientById(@Param("tenantId") UUID tenantId,
                                                       @Param("clientId") UUID clientId, @Param("id") UUID id);
}
