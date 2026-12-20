package za.co.handyflow.platform.supplychain.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.ap.application.ApFacade;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SC-1 (B4): Accounts Payable pays the bill, but a supply chain invoice handed to it stayed APPROVED for ever (so the overdue
 * job nagged daily and "paid" analytics read zero). Supply Chain now asks AP which of its handed-off bills are PAID and marks
 * its own invoice paid. Pull, not push, because AP may not depend on Supply Chain.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScInvoicePaymentSync {

    private final JdbcTemplate jdbc;
    private final ApFacade apFacade;
    private final SchedulerLease lease;

    @Scheduled(cron = "0 10 * * * *", zone = "Africa/Johannesburg")
    public void hourly() {
        lease.runExclusively("sc-invoice-payment-sync", Duration.ofMinutes(10), this::syncAll);
    }

    public record Open(UUID id, UUID tenant, UUID billId) {}

    /** Every business, newest handed-off invoices first, at most 500 a run. Returns how many were marked paid. */
    public int syncAll() {
        List<Open> open = jdbc.query("SELECT id, tenant_id, ap_bill_id FROM sc_supplier_invoices WHERE status = 'APPROVED' AND ap_bill_id IS NOT NULL ORDER BY updated_at DESC LIMIT 500",
                (rs, i) -> new Open(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)));
        Map<UUID, List<Open>> byTenant = new java.util.LinkedHashMap<>();
        for (Open o : open) byTenant.computeIfAbsent(o.tenant(), k -> new ArrayList<>()).add(o);
        int marked = 0;
        for (var e : byTenant.entrySet()) {
            try { marked += syncTenant(TenantId.of(e.getKey()), e.getValue()); }
            catch (RuntimeException ex) { log.warn("[SCM] Payment sync failed for a business: {}", ex.getMessage()); }
        }
        if (marked > 0) log.info("[SCM] {} supplier invoice(s) marked paid from Accounts Payable", marked);
        return marked;
    }

    /** One business's invoices (public so it can run when the invoice list is opened). */
    @Transactional
    public int syncTenant(TenantId t, List<Open> open) {
        Map<UUID, String> status = apFacade.billStatuses(t, open.stream().map(Open::billId).toList());
        int n = 0;
        for (Open o : open) {
            if (!"PAID".equals(status.get(o.billId()))) continue;
            n += jdbc.update("UPDATE sc_supplier_invoices SET status = 'PAID', paid_at = now(), payment_reference = COALESCE(payment_reference, 'Paid in Accounts Payable'), updated_at = now() "
                    + "WHERE id = ? AND tenant_id = ? AND status = 'APPROVED'", o.id(), t.getValue());
        }
        return n;
    }

    /** Catches up one business now, e.g. before showing its invoices. Never throws. */
    public void syncNow(TenantId t) {
        try {
            List<Open> open = jdbc.query("SELECT id, tenant_id, ap_bill_id FROM sc_supplier_invoices WHERE tenant_id = ? AND status = 'APPROVED' AND ap_bill_id IS NOT NULL LIMIT 200",
                    (rs, i) -> new Open(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)), t.getValue());
            if (!open.isEmpty()) syncTenant(t, open);
        } catch (RuntimeException e) {
            log.warn("[SCM] Could not catch up payments: {}", e.getMessage());
        }
    }
}
