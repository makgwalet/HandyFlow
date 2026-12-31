package za.co.handyflow.platform.legalpractice.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.legalpractice.domain.model.LpInvoicePayment;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LpInvoicePaymentRepository extends JpaRepository<LpInvoicePayment, UUID> {

    @Query("SELECT p FROM LpInvoicePayment p WHERE p.tenantId = :tenantId AND p.requestKey = :requestKey")
    Optional<LpInvoicePayment> findByRequestKey(UUID tenantId, String requestKey);

    @Query("SELECT p FROM LpInvoicePayment p WHERE p.tenantId = :tenantId AND p.invoiceId = :invoiceId ORDER BY p.paymentDate, p.createdAt")
    List<LpInvoicePayment> findForInvoice(UUID tenantId, UUID invoiceId);
}
