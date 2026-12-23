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
    private final InsBrokAccessService access;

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

    /** Whether cancelling a policy also credits what is still owing on its sent commission invoices. Off unless an admin turns it on. */
    @Transactional(readOnly = true)
    public boolean creditOnCancel(TenantId tenantId) {
        List<Boolean> rows = jdbc.queryForList("SELECT credit_on_cancel FROM insbrok_settings WHERE tenant_id = ?", Boolean.class, tenantId.getValue());
        return !rows.isEmpty() && Boolean.TRUE.equals(rows.get(0));
    }

    /** Whether non-admins are limited to the clients they look after. Off unless an admin turns it on. */
    @Transactional(readOnly = true)
    public boolean adviserScopeOn(TenantId tenantId) {
        return access.scopeOn(tenantId);
    }

    /** How many clients have no adviser yet: with adviser access on, only admins can see these. */
    @Transactional(readOnly = true)
    public int unassignedClients(TenantId tenantId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_clients WHERE tenant_id = ? AND deleted_at IS NULL AND adviser_user_id IS NULL",
                Integer.class, tenantId.getValue());
        return n == null ? 0 : n;
    }

    /** Saves the VAT rate and, when given, whether activating a policy raises a client commission invoice and whether adviser access is on. */
    @Transactional
    public void update(TenantId tenantId, BigDecimal vatRatePct, Boolean clientInvoiceOnActivation, Boolean adviserScopeOn, Boolean creditOnCancel, UUID userId) {
        InsBrokRules.requireVatRate(vatRatePct);
        boolean invoice = clientInvoiceOnActivation != null ? clientInvoiceOnActivation : clientInvoiceOnActivation(tenantId);
        boolean scope = adviserScopeOn != null ? adviserScopeOn : adviserScopeOn(tenantId);
        boolean credit = creditOnCancel != null ? creditOnCancel : creditOnCancel(tenantId);
        java.util.Map<String, Object> before = new java.util.LinkedHashMap<>(), after = new java.util.LinkedHashMap<>();
        before.put("VAT rate", vatRatePct(tenantId));
        before.put("client invoice on activation", clientInvoiceOnActivation(tenantId));
        before.put("adviser access", adviserScopeOn(tenantId));
        before.put("credit on cancel", creditOnCancel(tenantId));
        after.put("VAT rate", vatRatePct);
        after.put("adviser access", scope);
        after.put("credit on cancel", credit);
        after.put("client invoice on activation", invoice);
        history.record(tenantId, "SETTINGS", tenantId.getValue(), "UPDATED", InsBrokRules.changeSummary(before, after, true));
        jdbc.update("INSERT INTO insbrok_settings (tenant_id, vat_rate_pct, client_invoice_on_activation, adviser_scope_on, credit_on_cancel, updated_by, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET vat_rate_pct = EXCLUDED.vat_rate_pct, "
                + "client_invoice_on_activation = EXCLUDED.client_invoice_on_activation, adviser_scope_on = EXCLUDED.adviser_scope_on, credit_on_cancel = EXCLUDED.credit_on_cancel, "
                + "updated_by = EXCLUDED.updated_by, updated_at = now()", tenantId.getValue(), vatRatePct, invoice, scope, credit, userId);
    }
}
