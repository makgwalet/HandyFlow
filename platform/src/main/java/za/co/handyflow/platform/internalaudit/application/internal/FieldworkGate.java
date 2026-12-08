package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reads and sets the "fieldwork must be started" switch and refuses new work on engagements still in planning when it is on. */
@Service
@RequiredArgsConstructor
public class FieldworkGate {
    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public boolean isOn(UUID tenant) {
        List<Boolean> r = jdbc.queryForList("SELECT require_started FROM audit_access_settings WHERE tenant_id = ?", Boolean.class, tenant);
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    public void set(TenantId tenant, boolean on, UUID by) {
        boolean before = isOn(tenant.getValue());
        jdbc.update("INSERT INTO audit_access_settings (tenant_id, require_started, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET require_started = EXCLUDED.require_started, updated_by = EXCLUDED.updated_by, updated_at = now()", tenant.getValue(), on, by);
        trail.record(tenant, "AUDIT_FIELDWORK_GATE_CHANGED", "AUDIT_SETTINGS", tenant.getValue(), Map.of("requireStarted", before), Map.of("requireStarted", on));
    }

    /** Throws 409 when the switch is on and the engagement is still in planning. An unknown engagement is left for the service to report. */
    public void requireStarted(UUID engagementId) {
        UUID tenant = TenantContext.getTenantIdAsObject().getValue();
        if (!isOn(tenant)) return;
        List<String> s = jdbc.queryForList("SELECT status FROM audit_engagements WHERE tenant_id = ? AND id = ?", String.class, tenant, engagementId);
        if (s.isEmpty()) return;
        String problem = FieldworkGateRules.problem(true, s.get(0));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, FieldworkGateRules.CODE);
    }

    /** Same as {@link #requireStarted} for something opened by its own id (a sample item or a test). An id that matches nothing is left for the service to report. */
    public void requireStartedFor(EngagementAccess.Kind kind, UUID id) {
        UUID tenant = TenantContext.getTenantIdAsObject().getValue();
        if (!isOn(tenant)) return;
        List<UUID> e = jdbc.queryForList(kind.sql, UUID.class, tenant, id);
        if (e.isEmpty() || e.get(0) == null) return;
        requireStarted(e.get(0));
    }
}
