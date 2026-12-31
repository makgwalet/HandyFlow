package za.co.handyflow.platform.legalpractice.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.legalpractice.domain.model.LpInvoice;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LpInvoiceRepository extends JpaRepository<LpInvoice, UUID> {

    @Query("SELECT i FROM LpInvoice i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<LpInvoice> findActiveById(TenantId tenantId, UUID id);

    /** Held until the transaction ends: two payments on one invoice are handled one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM LpInvoice i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<LpInvoice> findForUpdate(TenantId tenantId, UUID id);

    @Query("""
        SELECT i FROM LpInvoice i
        WHERE i.tenantId = :tenantId AND i.clientId = :clientId
        ORDER BY i.issueDate DESC
        """)
    Page<LpInvoice> findAllForClient(TenantId tenantId, UUID clientId, Pageable pageable);

    @Query("SELECT i FROM LpInvoice i WHERE i.tenantId = :tenantId ORDER BY i.issueDate DESC")
    Page<LpInvoice> findAllForFirm(TenantId tenantId, Pageable pageable);

    /** The firm's invoices, leaving out those on a matter or client the signed-in user is walled from. */
    @Query("""
        SELECT i FROM LpInvoice i
        WHERE i.tenantId = :tenantId AND i.clientId NOT IN :barredClientIds
        AND (i.matterId IS NULL OR i.matterId NOT IN :barredMatterIds)
        ORDER BY i.issueDate DESC
        """)
    Page<LpInvoice> findAllForFirmExcluding(TenantId tenantId, List<UUID> barredMatterIds, List<UUID> barredClientIds, Pageable pageable);

    @Query("""
        SELECT i FROM LpInvoice i
        WHERE i.tenantId = :tenantId AND i.clientId = :clientId
        AND (i.matterId IS NULL OR i.matterId NOT IN :barredMatterIds)
        ORDER BY i.issueDate DESC
        """)
    Page<LpInvoice> findAllForClientExcluding(TenantId tenantId, UUID clientId, List<UUID> barredMatterIds, Pageable pageable);
}
