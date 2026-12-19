package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One read-only summary of a client: the latest policies, quote requests, claims, complaints and fees, as already recorded. It reads only; it
 * adds, changes and calculates nothing, and shows only figures staff typed. The client must be one the person may see (adviser and branch limits
 * apply, and a client they cannot see is "not found"). Onboarding, contact notes, people and change history are read from their own screens' endpoints.
 */
@Service
@RequiredArgsConstructor
public class InsBrokClientOverviewService {

    static final int LATEST = 10;

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;

    @Transactional(readOnly = true)
    public Map<String, Object> overview(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        List<Map<String, Object>> head = jdbc.queryForList(
                "SELECT id, client_name AS \"clientName\", client_type AS \"clientType\", contact_name AS \"contactName\", contact_email AS \"contactEmail\", contact_phone AS \"contactPhone\", active "
                        + "FROM insbrok_clients WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", tenantId.getValue(), clientId);
        if (head.isEmpty()) throw new ResourceNotFoundException("InsBrokClient", clientId.toString());
        Object t = tenantId.getValue();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("client", head.get(0));
        out.put("policies", jdbc.queryForList("SELECT p.id, p.policy_number AS \"policyNumber\", p.quote_reference AS \"quoteReference\", p.line_of_business AS \"lineOfBusiness\", p.status, "
                + "p.expiry_date AS \"expiryDate\", p.premium_amount AS \"premiumAmount\", p.premium_frequency AS \"premiumFrequency\", i.name AS \"insurerName\" "
                + "FROM insbrok_policies p JOIN insbrok_insurers i ON i.id = p.insurer_id AND i.tenant_id = p.tenant_id "
                + "WHERE p.tenant_id = ? AND p.client_id = ? ORDER BY p.created_at DESC LIMIT " + LATEST, t, clientId));
        out.put("quoteRequests", jdbc.queryForList("SELECT r.id, r.line_of_business AS \"lineOfBusiness\", r.description, r.status, "
                + "(SELECT count(*) FROM insbrok_quotes q WHERE q.tenant_id = r.tenant_id AND q.request_id = r.id) AS \"quoteCount\" "
                + "FROM insbrok_quote_requests r WHERE r.tenant_id = ? AND r.client_id = ? ORDER BY r.created_at DESC LIMIT " + LATEST, t, clientId));
        out.put("claims", jdbc.queryForList("SELECT k.id, p.policy_number AS \"policyNumber\", k.incident_date AS \"incidentDate\", k.status "
                + "FROM insbrok_claims k LEFT JOIN insbrok_policies p ON p.id = k.policy_id AND p.tenant_id = k.tenant_id "
                + "WHERE k.tenant_id = ? AND k.client_id = ? ORDER BY k.incident_date DESC LIMIT " + LATEST, t, clientId));
        out.put("complaints", jdbc.queryForList("SELECT id, received_on AS \"receivedOn\", subject, status FROM insbrok_complaints "
                + "WHERE tenant_id = ? AND client_id = ? ORDER BY received_on DESC LIMIT " + LATEST, t, clientId));
        out.put("fees", jdbc.queryForList("SELECT id, fee_type_name AS \"feeTypeName\", amount, charged_on AS \"chargedOn\", status FROM insbrok_client_fees "
                + "WHERE tenant_id = ? AND client_id = ? ORDER BY charged_on DESC LIMIT " + LATEST, t, clientId));
        return out;
    }
}
