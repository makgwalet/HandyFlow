package za.co.handyflow.platform.supplychain.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SC-7 (POPIA): lists inactive suppliers nobody has touched for N years and, on request, removes their contact person's name,
 * email and phone. The supplier's name, VAT, bank details and every order and invoice stay, because tax law needs them.
 * Nothing runs by itself: a person with SCM_SUPPLIER_PRIVACY chooses each supplier.
 */
@Service
@RequiredArgsConstructor
public class ScSupplierPrivacyService {

    public static final String REMOVED = "[removed]";
    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public List<Map<String, Object>> due(TenantId t, int years) {
        String bad = ScSupplierPrivacyRules.yearsProblem(years);
        if (bad != null) throw bad(bad);
        return jdbc.queryForList("""
                SELECT s.id, s.name, s.status, s.updated_at AS "lastChanged", s.contact_name AS "contactName"
                  FROM sc_suppliers s
                 WHERE s.tenant_id = ? AND s.deleted_at IS NULL AND s.status IN ('INACTIVE','BLACKLISTED')
                   AND s.updated_at < now() - (? * interval '1 year')
                   AND (s.contact_name IS DISTINCT FROM ? OR s.contact_email IS NOT NULL OR s.contact_phone IS NOT NULL)
                 ORDER BY s.updated_at
                """, t.getValue(), years, REMOVED);
    }

    @Transactional
    public void anonymise(TenantId t, UUID supplierId, UUID userId, String userName) {
        Map<String, Object> s;
        try {
            s = jdbc.queryForMap("SELECT status, contact_name, contact_email, contact_phone FROM sc_suppliers WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL FOR UPDATE",
                    t.getValue(), supplierId);
        } catch (org.springframework.dao.EmptyResultDataAccessException e) { throw new HandyFlowException("Supplier not found", HttpStatus.NOT_FOUND, "SUPPLIER_NOT_FOUND"); }
        int openOrders = jdbc.queryForObject("SELECT count(*) FROM sc_purchase_orders WHERE tenant_id = ? AND supplier_id = ? AND status NOT IN ('FULLY_RECEIVED','INVOICED','CLOSED','CANCELLED')",
                Integer.class, t.getValue(), supplierId);
        int openInvoices = jdbc.queryForObject("SELECT count(*) FROM sc_supplier_invoices WHERE tenant_id = ? AND supplier_id = ? AND status NOT IN ('PAID','CANCELLED')",
                Integer.class, t.getValue(), supplierId);
        boolean done = REMOVED.equals(s.get("contact_name")) && s.get("contact_email") == null && s.get("contact_phone") == null;
        String problem = ScSupplierPrivacyRules.anonymiseProblem((String) s.get("status"), openOrders, openInvoices, done);
        if (problem != null) throw bad(problem);
        jdbc.update("UPDATE sc_suppliers SET contact_name = ?, contact_email = NULL, contact_phone = NULL, updated_at = now() WHERE tenant_id = ? AND id = ?",
                REMOVED, t.getValue(), supplierId);
        // The audit line says who did it and when, but not what was removed.
        trail.record(t, "SCM_SUPPLIER_CONTACT_ANONYMISED", "SUPPLIER", supplierId, null, Map.of("by", userName == null ? "" : userName, "byId", String.valueOf(userId)));
    }

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "SUPPLIER_PRIVACY_INVALID"); }
}
