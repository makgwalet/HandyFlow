package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accounting.domain.repository.AccAccountRepository;
import za.co.handyflow.platform.accounting.domain.rules.RevenueRules;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Finds the income accounts an invoice's revenue (or a credit note's reversal of it) is posted to. If anything is unclear,
 * the lines do not add up, an account is missing or switched off, or reading the lines fails, the amount goes to the
 * default Revenue account exactly as before, so a posting is never lost or unbalanced because of this.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class InvoiceRevenueSplitter {

    private final InvoicingFacade invoicing;
    private final AccAccountRepository accounts;

    /** Account id to amount, in account-code order; the amounts add up to exactly {@code subtotal}. */
    Map<UUID, BigDecimal> forInvoice(TenantId tenantId, UUID invoiceId, BigDecimal subtotal, UUID defaultAccountId) {
        try {
            Map<String, BigDecimal> byCode = RevenueRules.split(subtotal, lines(tenantId, invoiceId));
            return toAccounts(tenantId, byCode, subtotal, defaultAccountId);
        } catch (RuntimeException e) {
            log.warn("[Accounting] Revenue split of invoice={} failed, posting to the default account: {}", invoiceId, e.getMessage());
            return single(defaultAccountId, subtotal);
        }
    }

    /** A credit note reverses the accounts its invoice was posted to, in the same proportions. */
    Map<UUID, BigDecimal> forCreditNote(TenantId tenantId, UUID invoiceId, BigDecimal creditSubtotal, UUID defaultAccountId) {
        if (invoiceId == null) return single(defaultAccountId, creditSubtotal);
        try {
            List<RevenueRules.Line> lines = lines(tenantId, invoiceId);
            BigDecimal invoiceSubtotal = lines.stream().map(l -> l.amount() == null ? BigDecimal.ZERO : l.amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
            Map<String, BigDecimal> byCode = RevenueRules.apportion(creditSubtotal, RevenueRules.split(invoiceSubtotal, lines));
            return toAccounts(tenantId, byCode, creditSubtotal, defaultAccountId);
        } catch (RuntimeException e) {
            log.warn("[Accounting] Revenue split of credit note on invoice={} failed, posting to the default account: {}", invoiceId, e.getMessage());
            return single(defaultAccountId, creditSubtotal);
        }
    }

    private List<RevenueRules.Line> lines(TenantId tenantId, UUID invoiceId) {
        return invoicing.revenueLines(tenantId, invoiceId).stream()
                .map(l -> new RevenueRules.Line(l.itemType(), l.amount())).toList();
    }

    private Map<UUID, BigDecimal> toAccounts(TenantId tenantId, Map<String, BigDecimal> byCode, BigDecimal total, UUID defaultAccountId) {
        if (byCode.isEmpty()) return single(defaultAccountId, total);
        Map<String, UUID> active = new HashMap<>();
        accounts.findAllActive(tenantId).forEach(a -> active.put(a.getAccountCode(), a.getId()));
        Map<UUID, BigDecimal> out = new LinkedHashMap<>();
        byCode.forEach((code, amount) -> out.merge(active.getOrDefault(code, defaultAccountId), amount, BigDecimal::add));
        return out;
    }

    private static Map<UUID, BigDecimal> single(UUID accountId, BigDecimal amount) {
        Map<UUID, BigDecimal> m = new LinkedHashMap<>();
        m.put(accountId, amount);
        return m;
    }
}
