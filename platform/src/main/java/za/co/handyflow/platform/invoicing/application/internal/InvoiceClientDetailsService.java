package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Adds or corrects a walk-in customer's address and VAT number on an invoice, including one already issued. */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceClientDetailsService {

    private final InvoiceRepository invoiceRepo;

    public record View(boolean walkin, String name, String address, String vatNumber) {}

    @Transactional(readOnly = true)
    public View view(TenantId tenantId, UUID invoiceId) {
        return toView(find(tenantId, invoiceId));
    }

    @Transactional
    public View update(TenantId tenantId, UUID invoiceId, String address, String vatNumber) {
        String problem = ClientDetailsRules.problem(address, vatNumber);
        if (problem != null) throw new IllegalArgumentException(problem);
        Invoice inv = find(tenantId, invoiceId);
        inv.updateClientDetails(address, vatNumber);
        invoiceRepo.save(inv);
        log.info("Client details changed on invoice={} tenant={}", invoiceId, tenantId.getValue());
        return toView(inv);
    }

    private Invoice find(TenantId tenantId, UUID invoiceId) {
        return invoiceRepo.findActiveByIdWithLineItems(tenantId, invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", invoiceId.toString()));
    }

    private static View toView(Invoice i) {
        return new View(i.getCustomerId() == null, i.getWalkinClientName(), i.getWalkinClientAddress(), i.getWalkinClientVatNumber());
    }
}
