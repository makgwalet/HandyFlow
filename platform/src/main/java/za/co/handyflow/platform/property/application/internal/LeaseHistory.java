package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The audit trail of lease status moves (who, when, why, from what to what). Rows are only ever added. */
@Component
@RequiredArgsConstructor
public class LeaseHistory {
    private final JdbcTemplate jdbc;

    public void record(TenantId t, UUID leaseId, String from, String to, String reason, String evidence, UUID actor, String label) {
        jdbc.update("INSERT INTO lease_status_history (tenant_id, lease_id, from_status, to_status, reason, evidence, actor_id, actor_label) VALUES (?,?,?,?,?,?,?,?)",
                t.getValue(), leaseId, from, to, reason, evidence, actor, label == null ? "SYSTEM" : label);
    }

    /** Stage while in a side process, otherwise the status. */
    public String lifecycleOf(TenantId t, UUID leaseId) {
        var r = jdbc.queryForList("SELECT COALESCE(stage, status) FROM leases WHERE id = ? AND tenant_id = ?", String.class, leaseId, t.getValue());
        return r.isEmpty() ? null : r.get(0);
    }

    public void clearStage(TenantId t, UUID leaseId) {
        jdbc.update("UPDATE leases SET stage = NULL WHERE id = ? AND tenant_id = ?", leaseId, t.getValue());
    }
}
