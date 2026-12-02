package za.co.handyflow.platform.usage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.usage.DeskUsageFacade;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Desk usage on the shared structure: counts come from usage_events (tickets) or are measured live (agents, storage, articles);
 * limits come from usage_limits for the company's tier (tenants.usage_tier). Report mode unless the Desk cap switch is on.
 * Only new tickets and new files can be refused; nothing existing is touched.
 */
@Service
@RequiredArgsConstructor
class DeskUsageService implements DeskUsageFacade {

    private static final Map<String, String> FEATURE_LABELS = Map.of(
            FEATURE_MAJOR_INCIDENT, "Major incident management",
            FEATURE_ADVANCED_AUTOMATION, "Advanced automation",
            FEATURE_CHANGE_MANAGEMENT, "Change management",
            FEATURE_ENTERPRISE_REPORTING, "Enterprise reporting");
    private static final List<String> FEATURE_ORDER = List.of(FEATURE_MAJOR_INCIDENT, FEATURE_ADVANCED_AUTOMATION,
            FEATURE_CHANGE_MANAGEMENT, FEATURE_ENTERPRISE_REPORTING);

    private final JdbcTemplate jdbc;

    @Value("${handyflow.usage.desk-hard-cap.enabled:false}")
    private boolean capEnabled;

    /** Same staged-rollout list the invoice and quote caps use. */
    @Value("${handyflow.usage.hard-cap.tenants:}")
    private String rolloutTenants;

    @Override
    @Transactional(readOnly = true)
    public Snapshot snapshot(TenantId tenantId) {
        LocalDate today = LocalDate.now(UsageService.SA);
        String period = String.format("%04d-%02d", today.getYear(), today.getMonthValue());
        String tier = tierOf(tenantId);
        long tickets = count("SELECT count(*) FROM usage_events WHERE tenant_id = ? AND metric = ? AND period = ?",
                tenantId.getValue(), DeskUsageRules.TICKETS, period);
        long agents = count("""
                SELECT count(DISTINCT u.id) FROM users u
                JOIN user_roles ur ON ur.user_id = u.id
                JOIN role_permissions rp ON rp.role_id = ur.role_id
                JOIN permissions p ON p.id = rp.permission_id AND p.name IN ('DESK_MANAGE', 'DESK_ADMIN')
                WHERE u.tenant_id = ? AND u.status = 'ACTIVE'
                """, tenantId.getValue());
        long storageMb = DeskUsageRules.megabytesUp(storageBytes(tenantId));
        long runs = count("SELECT count(*) FROM desk_automation_runs WHERE tenant_id = ? AND to_char(created_at, 'YYYY-MM') = ?", tenantId.getValue(), period);
        long articles = count("SELECT count(*) FROM desk_kb_articles WHERE tenant_id = ? AND status <> 'ARCHIVED'", tenantId.getValue());

        List<Meter> meters = new ArrayList<>();
        meters.add(meter(tier, DeskUsageRules.AGENTS, "Active agents", "agents", agents, true));
        meters.add(meter(tier, DeskUsageRules.TICKETS, "Tickets this month", "tickets", tickets, true));
        meters.add(meter(tier, DeskUsageRules.STORAGE_MB, "Ticket file storage", "MB", storageMb, true));
        meters.add(meter(tier, DeskUsageRules.KB_ARTICLES, "Knowledge articles", "articles", articles, true));
        meters.add(meter(tier, DeskUsageRules.AUTOMATIONS, "Automation runs this month", "runs", runs, true));
        meters.add(meter(tier, DeskUsageRules.API_CALLS, "API calls this month", "calls", 0, false));

        List<Feature> features = new ArrayList<>();
        for (String key : FEATURE_ORDER) features.add(new Feature(key, FEATURE_LABELS.get(key), featureOn(tier, key)));

        boolean provisional = tier != null && Boolean.TRUE.equals(single(
                "SELECT bool_or(provisional) FROM usage_limits WHERE tier = ? AND metric LIKE 'DESK\\_%'", Boolean.class, tier));
        boolean enforced = tier != null && capEnabled && DeskUsageRules.inRollout(rolloutTenants, String.valueOf(tenantId.getValue()));
        return new Snapshot(period, tier, provisional, enforced, meters, features);
    }

    @Override
    @Transactional(readOnly = true)
    public void requireTicketCapacity(TenantId tenantId) {
        if (!capOn(tenantId)) return;
        String tier = tierOf(tenantId);
        Integer limit = tier == null ? null : limit(tier, DeskUsageRules.TICKETS);
        if (limit == null) return;
        LocalDate today = LocalDate.now(UsageService.SA);
        String period = String.format("%04d-%02d", today.getYear(), today.getMonthValue());
        long used = count("SELECT count(*) FROM usage_events WHERE tenant_id = ? AND metric = ? AND period = ?",
                tenantId.getValue(), DeskUsageRules.TICKETS, period);
        if (!UsageRules.capAllows(used, limit)) {
            throw new HandyFlowException("You have created " + used + " of the " + limit + " tickets your plan allows this month ("
                    + period + "). Upgrade your plan or wait for next month. Tickets customers log through the portal are still accepted, "
                    + "and your existing tickets are not affected.", HttpStatus.CONFLICT, "DESK_TICKET_CAP_REACHED");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void requireStorageCapacity(TenantId tenantId, long addBytes) {
        if (!capOn(tenantId)) return;
        String tier = tierOf(tenantId);
        Integer limit = tier == null ? null : limit(tier, DeskUsageRules.STORAGE_MB);
        if (limit == null) return;
        long used = storageBytes(tenantId);
        if (!DeskUsageRules.storageAllows(used, addBytes, limit)) {
            throw new HandyFlowException("Your ticket file storage is full (" + DeskUsageRules.megabytesUp(used) + " of " + limit
                    + " MB). Remove files or upgrade your plan. Existing files stay available.", HttpStatus.CONFLICT, "DESK_STORAGE_CAP_REACHED");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void requireFeature(TenantId tenantId, String featureKey) {
        String tier = tierOf(tenantId);
        if (!featureOn(tier, featureKey)) {
            throw new HandyFlowException(FEATURE_LABELS.getOrDefault(featureKey, featureKey) + " is not included in your plan ("
                    + tier + "). Upgrade to use it.", HttpStatus.FORBIDDEN, "DESK_FEATURE_NOT_IN_TIER");
        }
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private boolean capOn(TenantId tenantId) {
        return capEnabled && DeskUsageRules.inRollout(rolloutTenants, String.valueOf(tenantId.getValue()));
    }

    private Meter meter(String tier, String key, String label, String unit, long used, boolean metered) {
        Integer limit = tier == null ? null : limit(tier, key);
        return new Meter(key, label, unit, used, limit, UsageRules.percent(used, limit), UsageRules.level(used, limit), metered);
    }

    private boolean featureOn(String tier, String featureKey) {
        if (tier == null) return true; // no tier assigned: nothing is guessed, nothing is restricted
        Long n = single("SELECT count(*) FROM tier_features WHERE tier = ? AND feature_key = ?", Long.class, tier, featureKey);
        return n != null && n > 0;
    }

    private String tierOf(TenantId tenantId) {
        return single("SELECT usage_tier FROM tenants WHERE id = ?", String.class, tenantId.getValue());
    }

    private long storageBytes(TenantId tenantId) {
        Long n = single("SELECT COALESCE(SUM(file_size), 0) FROM desk_attachments WHERE tenant_id = ? AND storage_key IS NOT NULL",
                Long.class, tenantId.getValue());
        return n == null ? 0 : n;
    }

    private long count(String sql, Object... args) {
        Long n = single(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private Integer limit(String tier, String metric) {
        return single("SELECT limit_value FROM usage_limits WHERE tier = ? AND metric = ? "
                + "AND effective_from <= (now() AT TIME ZONE 'Africa/Johannesburg')::date ORDER BY version DESC LIMIT 1", Integer.class, tier, metric);
    }

    private <T> T single(String sql, Class<T> type, Object... args) {
        List<T> rows = jdbc.queryForList(sql, type, args);
        return rows == null || rows.isEmpty() ? null : rows.get(0);
    }
}
