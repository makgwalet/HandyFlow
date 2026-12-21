package za.co.handyflow.platform.complianceservices.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceClient;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface ComplianceClientRepository extends JpaRepository<ComplianceClient, UUID> {

    @Query("SELECT c FROM ComplianceClient c WHERE c.tenantId.value = :#{#tenantId.value} AND c.id = :id")
    Optional<ComplianceClient> findByIdForTenant(@Param("tenantId") TenantId tenantId, @Param("id") UUID id);

    @Query("SELECT c FROM ComplianceClient c WHERE c.tenantId.value = :#{#tenantId.value} " +
           "AND (:status IS NULL OR c.status = :status) ORDER BY c.name")
    Page<ComplianceClient> findAll(@Param("tenantId") TenantId tenantId, @Param("status") String status, Pageable pageable);

    /** like is a lower-case pattern such as %name% or null for no search; mine switches the owner filter on. */
    @Query("SELECT c FROM ComplianceClient c WHERE c.tenantId.value = :#{#tenantId.value} " +
           "AND (:status IS NULL OR c.status = :status) " +
           "AND (:like IS NULL OR LOWER(c.name) LIKE :like OR LOWER(COALESCE(c.contactEmail, '')) LIKE :like) " +
           "AND (:mine = false OR c.ownerUserId = :owner) ORDER BY c.name")
    Page<ComplianceClient> search(@Param("tenantId") TenantId tenantId, @Param("status") String status, @Param("like") String like,
                                  @Param("mine") boolean mine, @Param("owner") UUID owner, Pageable pageable);

    @Query("SELECT COUNT(c) FROM ComplianceClient c WHERE c.tenantId.value = :#{#tenantId.value} AND c.status = :status")
    long countByStatus(@Param("tenantId") TenantId tenantId, @Param("status") String status);

    @Query("SELECT c FROM ComplianceClient c WHERE c.tenantId.value = :#{#tenantId.value} AND c.id IN :ids")
    java.util.List<ComplianceClient> findByIds(@Param("tenantId") TenantId tenantId, @Param("ids") java.util.Collection<UUID> ids);

    @Query("SELECT c FROM ComplianceClient c WHERE c.tenantId.value = :#{#tenantId.value} AND c.crmCustomerId = :crmCustomerId")
    Optional<ComplianceClient> findByCrmCustomerId(@Param("tenantId") TenantId tenantId, @Param("crmCustomerId") UUID crmCustomerId);

    @Query("SELECT c FROM ComplianceClient c WHERE c.tenantId.value = :#{#tenantId.value} AND c.registrationNumber = :registrationNumber")
    Optional<ComplianceClient> findByRegistrationNumber(@Param("tenantId") TenantId tenantId, @Param("registrationNumber") String registrationNumber);

    /** Tenants that have at least one active client: the ones whose deadlines need keeping up to date overnight. */
    @Query("SELECT DISTINCT c.tenantId.value FROM ComplianceClient c WHERE c.status = 'ACTIVE'")
    java.util.List<java.util.UUID> activeTenantIds();

    @Query("SELECT c.id FROM ComplianceClient c WHERE c.tenantId.value = :#{#tenantId.value} AND c.status = 'ACTIVE'")
    java.util.List<java.util.UUID> activeClientIds(@Param("tenantId") TenantId tenantId);
}
