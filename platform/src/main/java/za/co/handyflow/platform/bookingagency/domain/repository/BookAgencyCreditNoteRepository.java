package za.co.handyflow.platform.bookingagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyCreditNote;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookAgencyCreditNoteRepository extends JpaRepository<BookAgencyCreditNote, UUID> {

    @Query("SELECT c FROM BookAgencyCreditNote c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<BookAgencyCreditNote> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT c FROM BookAgencyCreditNote c WHERE c.invoiceId = :invoiceId ORDER BY c.createdAt")
    List<BookAgencyCreditNote> findByInvoice(@Param("invoiceId") UUID invoiceId);

    @Query("SELECT c FROM BookAgencyCreditNote c WHERE c.clientId = :clientId ORDER BY c.createdAt DESC")
    List<BookAgencyCreditNote> findByClient(@Param("clientId") UUID clientId);
}
