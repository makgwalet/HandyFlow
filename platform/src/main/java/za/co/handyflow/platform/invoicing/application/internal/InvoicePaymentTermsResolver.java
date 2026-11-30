package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;

/**
 * Resolves an invoice's due date from the company's payment terms (free text; see {@code PaymentTermsRules}
 * for what is understood). Text that cannot be read falls back to 30 days and is logged.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InvoicePaymentTermsResolver {

    private final TenantFacade tenantFacade;

    // Field-injected so hand-built resolvers in tests keep their constructor.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CustomerTermsService customerTerms;

    /** The due date for this customer: the terms agreed with them if any, otherwise the company's. */
    public LocalDate resolveDueDate(TenantId tenantId, java.util.UUID customerId, LocalDate issueDate) {
        String own = customerTerms == null || customerId == null ? null : customerTerms.get(tenantId, customerId);
        if (own != null) {
            var t = za.co.handyflow.platform.invoicing.domain.model.PaymentTermsRules.parse(own);
            if (t.understood()) return za.co.handyflow.platform.invoicing.domain.model.PaymentTermsRules.dueDate(t, issueDate);
            log.warn("Tenant={} customer={} terms '{}' not understood, using the company's", tenantId, customerId, own);
        }
        return resolveDueDate(tenantId, issueDate);
    }

    public LocalDate resolveDueDate(TenantId tenantId, LocalDate issueDate) {
        String raw = tenantFacade.findTenantDetails(tenantId)
                .map(t -> t.paymentTerms())
                .orElse(null);
        var terms = za.co.handyflow.platform.invoicing.domain.model.PaymentTermsRules.parse(raw);
        if (!terms.understood() && raw != null && !raw.isBlank()) {
            log.warn("Tenant={} paymentTerms='{}' not understood, using default {}d", tenantId, raw, terms.days());
        }
        return za.co.handyflow.platform.invoicing.domain.model.PaymentTermsRules.dueDate(terms, issueDate);
    }
}
