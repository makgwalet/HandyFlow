package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCreditNote;

import java.util.List;
import java.util.UUID;

public interface RecAgencyCreditNoteRepository extends JpaRepository<RecAgencyCreditNote, UUID> {

    @Query("SELECT c FROM RecAgencyCreditNote c WHERE c.tenantId = :tenantId AND c.invoiceId = :invoiceId ORDER BY c.issuedAt DESC")
    List<RecAgencyCreditNote> findForInvoice(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);
}
