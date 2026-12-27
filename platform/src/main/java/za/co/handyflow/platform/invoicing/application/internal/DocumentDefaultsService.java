package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ScopeFilter;
import za.co.handyflow.platform.shared.SettingOverrides;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The company's default notes for new invoices and quotes. */
@Service
@RequiredArgsConstructor
public class DocumentDefaultsService {

    private final JdbcTemplate jdbc;

    public record View(String invoiceNotes, String quoteNotes) {}

    @Transactional(readOnly = true)
    public View get(TenantId tenantId) {
        List<View> rows = jdbc.query("SELECT invoice_notes, quote_notes FROM inv_document_defaults WHERE tenant_id = ?",
                (rs, i) -> new View(rs.getString(1), rs.getString(2)), tenantId.getValue());
        return rows.isEmpty() ? new View(null, null) : rows.get(0);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SettingOverrides overrides;

    /** What a new document of a branch starts with: the branch's own notes where it has them, and otherwise the company's. */
    @Transactional(readOnly = true)
    public View get(TenantId tenantId, UUID branchId) {
        View company = get(tenantId);
        if (branchId == null || overrides == null) return company;
        var own = overrides.of(tenantId, ScopeFilter.Source.INVOICE_BRANCH, branchId, InvoicingSettings.INVOICE_NOTES, InvoicingSettings.QUOTE_NOTES);
        return new View(SettingOverrides.pick(own, InvoicingSettings.INVOICE_NOTES, company.invoiceNotes()), SettingOverrides.pick(own, InvoicingSettings.QUOTE_NOTES, company.quoteNotes()));
    }

    @Transactional
    public View save(TenantId tenantId, String invoiceNotes, String quoteNotes, UUID userId) {
        String problem = DocumentDefaultsRules.problem("The invoice notes", invoiceNotes);
        if (problem == null) problem = DocumentDefaultsRules.problem("The quote notes", quoteNotes);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_DOCUMENT_DEFAULTS");
        View v = new View(DocumentDefaultsRules.clean(invoiceNotes), DocumentDefaultsRules.clean(quoteNotes));
        jdbc.update("""
                INSERT INTO inv_document_defaults (tenant_id, invoice_notes, quote_notes, updated_by) VALUES (?,?,?,?)
                ON CONFLICT (tenant_id) DO UPDATE SET invoice_notes = EXCLUDED.invoice_notes, quote_notes = EXCLUDED.quote_notes,
                    updated_at = NOW(), updated_by = EXCLUDED.updated_by
                """, tenantId.getValue(), v.invoiceNotes(), v.quoteNotes(), userId);
        return v;
    }
}
