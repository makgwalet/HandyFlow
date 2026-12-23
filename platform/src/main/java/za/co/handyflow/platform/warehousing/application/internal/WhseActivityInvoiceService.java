package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Activity billing, part 3: the link between a client's activity charges and an invoice. Called from invoice preparation and rejection,
 * inside their transaction. For a client whose switch is on, the invoice's handling fee is the sum of the client's unbilled charges
 * dated on or before the invoice's period end, and those charges are linked to the invoice. Rejecting the invoice unlinks them so the
 * next invoice picks them up. Figures on a charge never change; only this link does.
 */
@Service
@RequiredArgsConstructor
public class WhseActivityInvoiceService {

    private final JdbcTemplate jdbc;

    /** The charges an invoice would pick up, and what they come to (two decimals). */
    public record Pick(List<UUID> ids, BigDecimal total) {}

    public boolean enabled(TenantId tenantId, UUID clientId) {
        List<Boolean> on = jdbc.query("SELECT activity_billing FROM whse_clients WHERE id = ? AND tenant_id = ?",
                (rs, i) -> rs.getBoolean(1), clientId, tenantId.getValue());
        return !on.isEmpty() && on.get(0);
    }

    public Pick pick(TenantId tenantId, UUID clientId, LocalDate through) {
        List<UUID> ids = new ArrayList<>();
        List<BigDecimal> amounts = new ArrayList<>();
        jdbc.query("""
                SELECT id, amount FROM whse_activity_accruals
                 WHERE tenant_id = ? AND client_id = ? AND billing_invoice_id IS NULL AND event_date <= ?
                 ORDER BY event_date, created_at""", rs -> {
            ids.add(rs.getObject("id", UUID.class));
            amounts.add(rs.getBigDecimal("amount"));
        }, tenantId.getValue(), clientId, java.sql.Date.valueOf(through));
        return new Pick(ids, WhseActivityRules.total(amounts));
    }

    /** Links the charges to the invoice. Refuses (and so rolls the invoice back) if any of them was taken by another invoice meanwhile. */
    public void attach(TenantId tenantId, List<UUID> ids, UUID invoiceId) {
        for (UUID id : ids) {
            int n = jdbc.update("UPDATE whse_activity_accruals SET billing_invoice_id = ? WHERE tenant_id = ? AND id = ? AND billing_invoice_id IS NULL",
                    invoiceId, tenantId.getValue(), id);
            if (n != 1) throw new IllegalStateException("An activity charge was billed by another invoice at the same time. Prepare the invoice again.");
        }
    }

    /** Gives the charges back when an invoice is rejected. @return how many were released */
    public int release(TenantId tenantId, UUID invoiceId) {
        return jdbc.update("UPDATE whse_activity_accruals SET billing_invoice_id = NULL WHERE tenant_id = ? AND billing_invoice_id = ?",
                tenantId.getValue(), invoiceId);
    }
}
