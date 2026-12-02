package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInvoice;

import java.util.Optional;
import java.util.UUID;

public interface RecAgencyInvoiceRepository extends JpaRepository<RecAgencyInvoice, UUID> {

    @Query("SELECT i FROM RecAgencyInvoice i WHERE i.clientId = :clientId ORDER BY i.invoiceDate DESC")
    Page<RecAgencyInvoice> findByClient(@Param("clientId") UUID clientId, Pageable pageable);

    @Query("SELECT i FROM RecAgencyInvoice i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<RecAgencyInvoice> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Same as above but holds a row lock until the transaction ends, so two payments on one invoice are handled one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM RecAgencyInvoice i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<RecAgencyInvoice> findByTenantAndIdForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The invoice of one placement, if any. Replaces a findAll() that read every company's invoices. */
    @Query("SELECT i FROM RecAgencyInvoice i WHERE i.tenantId = :tenantId AND i.placementId = :placementId")
    Optional<RecAgencyInvoice> findByTenantAndPlacementId(@Param("tenantId") UUID tenantId, @Param("placementId") UUID placementId);

    boolean existsByPlacementId(UUID placementId);

    @Query("SELECT i FROM RecAgencyInvoice i WHERE i.tenantId = :tenantId ORDER BY i.invoiceDate DESC, i.createdAt DESC")
    java.util.List<RecAgencyInvoice> findAllForTenant(@Param("tenantId") UUID tenantId);
}
