package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** The short database steps around invoicing a sale, each in its own transaction so a failure in Invoicing cannot roll back the record of it. */
@Component
@RequiredArgsConstructor
public class PosAccountInvoicingTx {

    static final Duration STALE_CLAIM = Duration.ofMinutes(15);

    private final PosTransactionRepository sales;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void claim(TenantId tenantId, UUID id) {
        Instant now = Instant.now();
        if (sales.claimForInvoicing(tenantId, id, now, now.minus(STALE_CLAIM)) != 1) {
            throw new BusinessException("This sale is already invoiced, being invoiced, or has an invoice that still needs a person to look at it. Refresh the list.");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void link(TenantId tenantId, UUID id, UUID invoiceId, String invoiceNumber, String note) {
        sales.markInvoiced(tenantId, id, invoiceId, invoiceNumber, trim(note));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(TenantId tenantId, UUID id, String message) { sales.markInvoiceFailed(tenantId, id, trim(message)); }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notLinked(TenantId tenantId, UUID id, UUID invoiceId, String invoiceNumber, String message) {
        sales.markInvoiceNotLinked(tenantId, id, invoiceId, invoiceNumber, trim(message));
    }

    private static String trim(String m) { return m == null ? null : (m.length() > 500 ? m.substring(0, 500) : m); }
}
