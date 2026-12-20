package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.TenantId;

/** Whether this tenant runs new leases through the governed lifecycle (draft, review, signatures). Off keeps the old behaviour: a new lease is active at once. */
@Component
@RequiredArgsConstructor
public class LeaseWorkflowSettings {
    private final JdbcTemplate jdbc;

    public boolean enabled(TenantId t) {
        var r = jdbc.queryForList("SELECT lease_workflow FROM property_settings WHERE tenant_id = ?", Boolean.class, t.getValue());
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    public void set(TenantId t, boolean on) {
        jdbc.update("INSERT INTO property_settings (tenant_id, lease_workflow) VALUES (?, ?) ON CONFLICT (tenant_id) DO UPDATE SET lease_workflow = EXCLUDED.lease_workflow", t.getValue(), on);
    }
}
