package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.TenantId;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Writes this module's critical actions to the shared, append-only audit trail (audit D7). Every action is filed against the tender, so one tender's
 * whole history reads in one place; documents are filed against themselves. The write joins the caller's transaction: an action that cannot be recorded
 * does not happen.
 * <p>
 * Action codes (60 characters at most): TENDER_CREATED, TENDER_DETAILS_CHANGED, TENDER_STATUS_CHANGED, TENDER_OUTCOME_RECORDED, TENDER_REQUIREMENT_ADDED,
 * TENDER_REQUIREMENT_STATUS_CHANGED, TENDER_REQUIREMENT_REWORDED, TENDER_REQUIREMENT_REMOVED, TENDER_PERSONNEL_ADDED, TENDER_PERSONNEL_REMOVED,
 * TENDER_PRICING_SETTINGS_CHANGED, TENDER_PRICE_LINE_ADDED, TENDER_PRICE_LINE_CHANGED, TENDER_PRICE_LINE_REMOVED, TENDER_SUBMISSION_RECORDED,
 * TENDER_RECEIPT_CONFIRMED, TENDER_SUBMISSION_FAILED, COMPLIANCE_DOCUMENT_UPLOADED, COMPLIANCE_DOCUMENT_VERIFIED, COMPLIANCE_DOCUMENT_DELETED.
 */
@Component
@RequiredArgsConstructor
public class TenderAuditLog {

    static final String TENDER = "TENDER";
    static final String DOCUMENT = "COMPLIANCE_DOCUMENT";

    private final AuditTrailFacade trail;

    /** Something happened to a tender (or to a line, person or submission that belongs to it). */
    public void tender(TenantId tenantId, String action, UUID tenderId, Map<String, ?> before, Map<String, ?> after) {
        trail.record(tenantId, action, TENDER, tenderId, before, after);
    }

    public void document(TenantId tenantId, String action, UUID documentId, Map<String, ?> before, Map<String, ?> after) {
        trail.record(tenantId, action, DOCUMENT, documentId, before, after);
    }

    /** Pairs of name, value; a pair whose value is null is left out (Map.of would refuse it). Values are stored as given, so pass text, numbers and booleans. */
    public static Map<String, Object> details(Object... pairs) {
        if (pairs.length % 2 != 0) throw new IllegalArgumentException("details takes name and value pairs");
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i + 1] != null) out.put(String.valueOf(pairs[i]), pairs[i + 1] instanceof UUID || pairs[i + 1] instanceof java.time.temporal.TemporalAccessor
                    || pairs[i + 1] instanceof java.math.BigDecimal ? pairs[i + 1].toString() : pairs[i + 1]);
        }
        return out;
    }
}
