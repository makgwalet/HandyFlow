package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Engagement scoping: reads the company switch and answers "may this person see this engagement". A person who may not gets 404, so the engagement's existence is not revealed. */
@Service
@RequiredArgsConstructor
public class EngagementAccess {
    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public boolean isOn(UUID tenant) {
        List<Boolean> r = jdbc.queryForList("SELECT engagement_scoping FROM audit_access_settings WHERE tenant_id = ?", Boolean.class, tenant);
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    public void set(TenantId tenant, boolean on, UUID by) {
        boolean before = isOn(tenant.getValue());
        jdbc.update("INSERT INTO audit_access_settings (tenant_id, engagement_scoping, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET engagement_scoping = EXCLUDED.engagement_scoping, updated_by = EXCLUDED.updated_by, updated_at = now()", tenant.getValue(), on, by);
        trail.record(tenant, "AUDIT_ENGAGEMENT_SCOPING_CHANGED", "AUDIT_SETTINGS", tenant.getValue(), java.util.Map.of("engagementScoping", before), java.util.Map.of("engagementScoping", on));
    }

    private static Set<String> authorities() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a == null ? Set.of() : a.getAuthorities().stream().map(x -> x.getAuthority()).collect(Collectors.toSet());
    }

    /** Throws 404 when scoping is on and the current user may not see the engagement. Does nothing when scoping is off. */
    public void require(UUID engagementId) {
        UUID tenant = TenantContext.getTenantIdAsObject().getValue();
        if (!isOn(tenant)) return;
        if (EngagementAccessRules.seesAll(authorities())) return;
        UUID me = TenantContext.getCurrentUserId();
        if (!EngagementAccessRules.mayView(true, false, assigned(tenant, engagementId, me), created(tenant, engagementId, me)))
            throw new HandyFlowException("Engagement not found", HttpStatus.NOT_FOUND, "ENGAGEMENT_NOT_FOUND");
    }

    /** The engagements the current user may see, or null when there is no restriction (scoping off, or the user sees all). */
    public Set<UUID> visibleIds() {
        UUID tenant = TenantContext.getTenantIdAsObject().getValue();
        if (!isOn(tenant) || EngagementAccessRules.seesAll(authorities())) return null;
        UUID me = TenantContext.getCurrentUserId();
        return jdbc.queryForList("SELECT engagement_id FROM audit_engagement_assignments WHERE tenant_id = ? AND user_id = ? "
                + "UNION SELECT id FROM audit_engagements WHERE tenant_id = ? AND created_by = ?", UUID.class, tenant, me, tenant, me).stream().collect(Collectors.toSet());
    }

    private boolean assigned(UUID tenant, UUID engagement, UUID user) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_engagement_assignments WHERE tenant_id = ? AND engagement_id = ? AND user_id = ?)", Boolean.class, tenant, engagement, user));
    }

    private boolean created(UUID tenant, UUID engagement, UUID user) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_engagements WHERE tenant_id = ? AND id = ? AND created_by = ?)", Boolean.class, tenant, engagement, user));
    }
}
