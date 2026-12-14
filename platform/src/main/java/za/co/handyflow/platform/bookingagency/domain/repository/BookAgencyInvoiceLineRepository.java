package za.co.handyflow.platform.bookingagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyInvoiceLine;

import java.util.List;
import java.util.UUID;

public interface BookAgencyInvoiceLineRepository extends JpaRepository<BookAgencyInvoiceLine, UUID> {

    @Query("SELECT l FROM BookAgencyInvoiceLine l WHERE l.invoiceId = :invoiceId ORDER BY l.lineNo")
    List<BookAgencyInvoiceLine> findByInvoice(@Param("invoiceId") UUID invoiceId);
}
