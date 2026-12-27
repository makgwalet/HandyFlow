package za.co.handyflow.platform.invoicing.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceWriteOff;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceWriteOffRepository extends JpaRepository<InvoiceWriteOff, UUID> {

    @Query("SELECT w FROM InvoiceWriteOff w WHERE w.tenantId = :tenantId AND w.id = :id")
    Optional<InvoiceWriteOff> findOwned(UUID tenantId, UUID id);

    @Query("SELECT w FROM InvoiceWriteOff w WHERE w.tenantId = :tenantId AND w.invoiceId = :invoiceId ORDER BY w.seq")
    List<InvoiceWriteOff> findForInvoice(UUID tenantId, UUID invoiceId);

    /** Every write-off of this customer's invoices, in the order of {@link #findForInvoice}. */
    @Query("SELECT w FROM InvoiceWriteOff w WHERE w.tenantId = :tenantId "
            + "AND w.invoiceId IN (SELECT i.id FROM Invoice i WHERE i.tenantId.value = :tenantId AND i.customerId = :customerId AND i.deletedAt IS NULL) ORDER BY w.seq")
    List<InvoiceWriteOff> findForCustomer(UUID tenantId, UUID customerId);

    @Query("SELECT w FROM InvoiceWriteOff w WHERE w.tenantId = :tenantId AND (:status IS NULL OR w.status = :status) ORDER BY w.requestedAt DESC")
    List<InvoiceWriteOff> findByStatus(UUID tenantId, String status, org.springframework.data.domain.Pageable most);

    @Query("SELECT COALESCE(MAX(w.seq), 0) FROM InvoiceWriteOff w WHERE w.invoiceId = :invoiceId")
    int maxSeq(UUID invoiceId);
}
