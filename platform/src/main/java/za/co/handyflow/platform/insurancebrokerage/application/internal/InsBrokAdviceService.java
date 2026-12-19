package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Records of needs discussed with a client and of advice given. Typed by staff; a record only: nothing is rated, suggested or checked, and no
 * standard is claimed. A saved record is never changed or removed. A correction is a new entry that points at the original (same client and kind),
 * and the original stays as it was. The person recording is the signed-in person. Adviser and branch access apply through the client. The history
 * keeps only that a record or a correction was added, never any of its text.
 */
@Service
@RequiredArgsConstructor
public class InsBrokAdviceService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        return jdbc.queryForList("SELECT a.id, a.kind, a.occurred_on AS \"occurredOn\", a.policy_id AS \"policyId\", p.policy_number AS \"policyNumber\", "
                + "a.needs_discussed AS \"needsDiscussed\", a.cover_considered AS \"coverConsidered\", a.advice_summary AS \"adviceSummary\", a.client_decision AS \"clientDecision\", "
                + "a.correction_of_id AS \"correctionOfId\", a.correction_note AS \"correctionNote\", a.recorded_by AS \"recordedBy\", a.created_at AS \"createdAt\", "
                + "(SELECT count(*) FROM insbrok_advice_records c WHERE c.tenant_id = a.tenant_id AND c.correction_of_id = a.id) AS \"correctionCount\" "
                + "FROM insbrok_advice_records a LEFT JOIN insbrok_policies p ON p.id = a.policy_id AND p.tenant_id = a.tenant_id "
                + "WHERE a.tenant_id = ? AND a.client_id = ? ORDER BY a.occurred_on DESC, a.created_at DESC LIMIT 500", tenantId.getValue(), clientId);
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID clientId, String kind, LocalDate occurredOn, UUID policyId, String needs, String cover, String summary,
                       String decision, UUID correctionOfId, String correctionNote, UUID userId) {
        InsBrokRules.requireAdvice(kind, occurredOn, needs, cover, summary, decision, correctionOfId != null, correctionNote, LocalDate.now());
        if (userId == null) throw new IllegalArgumentException("Sign in to record advice");
        access.requireClient(tenantId, clientId);
        if (policyId != null) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_policies WHERE tenant_id = ? AND id = ? AND client_id = ?", Integer.class, tenantId.getValue(), policyId, clientId);
            if (n == null || n == 0) throw new IllegalArgumentException("That policy does not belong to this client");
        }
        if (correctionOfId != null) {
            List<Map<String, Object>> o = jdbc.queryForList("SELECT client_id, kind FROM insbrok_advice_records WHERE tenant_id = ? AND id = ?", tenantId.getValue(), correctionOfId);
            if (o.isEmpty() || !clientId.equals(o.get(0).get("client_id"))) throw new ResourceNotFoundException("InsBrokAdviceRecord", correctionOfId.toString());
            if (!kind.equals(o.get(0).get("kind"))) throw new IllegalArgumentException("A correction must be of the same kind as the record it corrects");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_advice_records (id, tenant_id, client_id, kind, occurred_on, policy_id, needs_discussed, cover_considered, advice_summary, client_decision, "
                        + "correction_of_id, correction_note, recorded_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), clientId, kind, Date.valueOf(occurredOn), policyId, blankToNull(needs), blankToNull(cover), blankToNull(summary), blankToNull(decision),
                correctionOfId, blankToNull(correctionNote), userId);
        history.record(tenantId, "CLIENT", clientId, correctionOfId == null ? "ADVICE_RECORDED" : "ADVICE_CORRECTED", correctionOfId == null ? "Needs or advice record added" : "Correction added");
        return id;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
