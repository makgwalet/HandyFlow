package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Map;
import java.util.UUID;

/**
 * Writes the practice side's tender actions to the shared append-only audit trail, filed against the client tender, in the caller's transaction (same
 * approach as compliancetender.TenderAuditLog). Action codes are CLIENT_TENDER_CREATED, CLIENT_TENDER_STATUS_CHANGED, CLIENT_TENDER_OUTCOME_RECORDED,
 * CLIENT_TENDER_REQUIREMENT_ADDED, CLIENT_TENDER_REQUIREMENT_STATUS_CHANGED, CLIENT_TENDER_PERSONNEL_ADDED, CLIENT_TENDER_PERSONNEL_REMOVED,
 * CLIENT_TENDER_PRICING_SETTINGS_CHANGED, CLIENT_TENDER_PRICE_LINE_ADDED, CLIENT_TENDER_PRICE_LINE_CHANGED and CLIENT_TENDER_PRICE_LINE_REMOVED.
 */
@Component
@RequiredArgsConstructor
public class ClientTenderAuditLog {

    static final String ITEM_TYPE = "CLIENT_TENDER";

    private final AuditTrailFacade trail;

    public void record(TenantId tenantId, String action, UUID clientTenderId, Map<String, ?> before, Map<String, ?> after) {
        trail.record(tenantId, action, ITEM_TYPE, clientTenderId, before, after);
    }
}
