package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientAgreement;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyClientAgreementRepository extends JpaRepository<RecAgencyClientAgreement, UUID> {

    @Query("SELECT a FROM RecAgencyClientAgreement a WHERE a.tenantId = :tenantId AND a.clientId = :clientId ORDER BY a.validFrom DESC, a.createdAt DESC")
    List<RecAgencyClientAgreement> findForClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);

    @Query("SELECT a FROM RecAgencyClientAgreement a WHERE a.tenantId = :tenantId AND a.id = :id")
    Optional<RecAgencyClientAgreement> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT a FROM RecAgencyClientAgreement a WHERE a.tenantId = :tenantId")
    List<RecAgencyClientAgreement> findAllForTenant(@Param("tenantId") UUID tenantId);
}
