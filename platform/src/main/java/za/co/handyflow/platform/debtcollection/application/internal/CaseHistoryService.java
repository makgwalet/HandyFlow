package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Read-only history of a case: the case audit trail together with the events already kept for notices, handovers and
 * promises to pay. It writes nothing and changes none of those services.
 */
@Service
@RequiredArgsConstructor
public class CaseHistoryService {

    public record HistoryEvent(UUID id, String source, String eventType, String detail, UUID actorUserId, String actorUserName, Instant createdAt) {}

    static final String SQL =
            "SELECT id, 'CASE' AS source, event_type, detail, actor_user_id, actor_user_name, created_at FROM debtcollection_case_audit_events WHERE tenant_id = ? AND case_id = ? "
                    + "UNION ALL SELECT id, subject_type AS source, event_type, detail, actor_user_id, actor_user_name, created_at FROM debtcollection_legal_events WHERE tenant_id = ? AND case_id = ? AND subject_type IN ('NOTICE', 'HANDOVER') "
                    + "UNION ALL SELECT id, 'PROMISE' AS source, event_type, detail, actor_user_id, actor_user_name, created_at FROM debtcollection_ptp_events WHERE tenant_id = ? AND case_id = ? "
                    + "ORDER BY created_at DESC, id LIMIT 2000";

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<HistoryEvent> history(TenantId tenantId, UUID caseId) {
        UUID t = tenantId.getValue();
        return jdbc.query(SQL, (rs, i) -> new HistoryEvent(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getObject(5, UUID.class), rs.getString(6), rs.getTimestamp(7).toInstant()), t, caseId, t, caseId, t, caseId);
    }
}
