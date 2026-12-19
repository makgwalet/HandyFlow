package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Per-company settings for the brokerage. Today only the VAT rate charged on commission invoices; zero until set. */
@Service
@RequiredArgsConstructor
public class InsBrokSettingsService {

    private final JdbcTemplate jdbc;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public BigDecimal vatRatePct(TenantId tenantId) {
        List<BigDecimal> rows = jdbc.queryForList(
                "SELECT vat_rate_pct FROM insbrok_settings WHERE tenant_id = ?", BigDecimal.class, tenantId.getValue());
        return rows.isEmpty() ? BigDecimal.ZERO : rows.get(0);
    }

    /** True (the long-standing behaviour) unless an admin has turned the client commission invoice off. */
    @Transactional(readOnly = true)
    public boolean clientInvoiceOnActivation(TenantId tenantId) {
        List<Boolean> rows = jdbc.queryForList(
                "SELECT client_invoice_on_activation FROM insbrok_settings WHERE tenant_id = ?", Boolean.class, tenantId.getValue());
        return rows.isEmpty() || rows.get(0);
    }

    /** Saves the VAT rate and, when given, whether activating a policy raises a client commission invoice. */
    @Transactional
    public void update(TenantId tenantId, BigDecimal vatRatePct, Boolean clientInvoiceOnActivation, UUID userId) {
        InsBrokRules.requireVatRate(vatRatePct);
        boolean invoice = clientInvoiceOnActivation != null ? clientInvoiceOnActivation : clientInvoiceOnActivation(tenantId);
        java.util.Map<String, Object> before = new java.util.LinkedHashMap<>(), after = new java.util.LinkedHashMap<>();
        before.put("VAT rate", vatRatePct(tenantId));
        before.put("client invoice on activation", clientInvoiceOnActivation(tenantId));
        after.put("VAT rate", vatRatePct);
        after.put("client invoice on activation", invoice);
        history.record(tenantId, "SETTINGS", tenantId.getValue(), "UPDATED", InsBrokRules.changeSummary(before, after, true));
        jdbc.update("INSERT INTO insbrok_settings (tenant_id, vat_rate_pct, client_invoice_on_activation, updated_by, updated_at) "
                + "VALUES (?, ?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET vat_rate_pct = EXCLUDED.vat_rate_pct, "
                + "client_invoice_on_activation = EXCLUDED.client_invoice_on_activation, "
                + "updated_by = EXCLUDED.updated_by, updated_at = now()", tenantId.getValue(), vatRatePct, invoice, userId);
    }
}
