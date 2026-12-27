package za.co.handyflow.platform.identity.onboarding;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.onboarding.SetupStep.Need;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SetupCheck;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The setup checklist of a company: what fits its size, with the first task of each module it holds. Progress is kept per step, so several people can share
 * the work. A step counts as done when the records show it, whoever did it; a step that cannot be seen that way is ticked by hand.
 */
@Service
public class Checklist {

    public enum State { OPEN, DONE, SKIPPED }

    /**
     * @param seen   HandyFlow saw that it is done, so it cannot be reopened here
     * @param mine   the person asking may do it
     * @param who    the right that is needed, for "ask someone who may ..."; null when everyone does it for themselves
     */
    public record Item(String key, String module, String title, String why, String path, boolean must, State state, boolean seen, boolean canSkip, boolean mine, String who, Instant at) {}

    /** @param sizeBand null for a company from before there was a checklist; then there are no items */
    public record View(String sizeBand, List<Item> items, long done, int total) {}

    private record Row(String key, State state, Instant at) {}

    private final JdbcTemplate jdbc;
    private final Map<String, ModuleFirstTask> tasks;
    private final Map<String, SetupCheck> checks;

    public Checklist(JdbcTemplate jdbc, List<ModuleFirstTask> tasks, List<SetupCheck> checks) {
        this.jdbc = jdbc;
        this.tasks = tasks.stream().collect(Collectors.toMap(ModuleFirstTask::moduleKey, Function.identity()));
        this.checks = checks.stream().collect(Collectors.toMap(SetupCheck::step, Function.identity()));
    }

    /** The list as it is on the first day. */
    @Transactional
    public void create(UUID tenantId, SizeBand band, List<String> modules) {
        SetupStep.plan(band, withInvoicing(modules)).forEach((key, need) -> add(tenantId, key, need));
    }

    @Transactional
    public View of(UUID tenantId, UUID userId, Set<String> rights) {
        SizeBand band = band(tenantId);
        if (band == null) return new View(null, List.of(), 0, 0);
        Map<String, Row> rows = rows(tenantId);
        Map<String, Need> plan = SetupStep.plan(band, withInvoicing(modules(tenantId, rows)));
        plan.forEach((key, need) -> { if (!rows.containsKey(key)) { add(tenantId, key, need); rows.put(key, new Row(key, State.OPEN, null)); } });   // a module that was added later

        List<Item> items = new ArrayList<>();
        plan.forEach((key, need) -> { Item i = item(tenantId, userId, rights, rows.get(key), need); if (i != null) items.add(i); });
        return new View(band.code(), items, items.stream().filter(i -> i.state() != State.OPEN).count(), items.size());
    }

    /** Ticks, skips or reopens one step. */
    @Transactional
    public View set(UUID tenantId, UUID userId, Set<String> rights, String key, State state) {
        Item item = of(tenantId, userId, rights).items().stream().filter(i -> i.key().equals(key)).findFirst()
                .orElseThrow(() -> new HandyFlowException("There is no such step.", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        if (item.seen()) throw refused("This step is done already.");
        if (state == State.SKIPPED && !item.canSkip()) throw refused("This step cannot be skipped.");
        if (state == State.DONE && !item.canSkip()) throw refused("This step ticks itself once it is done.");
        jdbc.update("UPDATE onboarding_items SET state = ?, state_by = ?, state_at = now() WHERE tenant_id = ? AND item_key = ?", state.name(), userId, tenantId, key);
        return of(tenantId, userId, rights);
    }

    private Item item(UUID tenantId, UUID userId, Set<String> rights, Row row, Need need) {
        boolean must = need == Need.MUST;
        if (row.key().startsWith("MODULE:")) {
            String module = row.key().substring("MODULE:".length());
            ModuleFirstTask t = tasks.get(module);
            if (t == null) return null;   // a module without a task has nothing to show
            ModuleFirstTask.Task task = t.firstTask();
            boolean seen = t.started(tenantId);
            return new Item(row.key(), module, task.title(), null, task.path(), must, seen ? State.DONE : row.state(), seen, true, rights.contains(task.permission()), task.permission(), row.at());
        }
        SetupStep s = SetupStep.valueOf(row.key());
        boolean seen = seen(s, tenantId, userId);
        return new Item(row.key(), null, s.title, s.why, s.path, must, seen ? State.DONE : row.state(), seen, s.canSkip, s.permission == null || rights.contains(s.permission), s.permission, row.at());
    }

    private boolean seen(SetupStep step, UUID tenantId, UUID userId) {
        return switch (step) {
            case VERIFY_EMAIL -> yes("SELECT email_verified FROM users WHERE tenant_id = ? AND id = ?", tenantId, userId);
            case TWO_FACTOR -> yes("SELECT EXISTS (SELECT 1 FROM user_mfa WHERE tenant_id = ? AND user_id = ? AND confirmed_at IS NOT NULL)", tenantId, userId);
            case BUSINESS_DETAILS -> yes("SELECT COALESCE(address ->> 'street', '') <> '' AND COALESCE(phone, '') <> '' FROM tenants WHERE id = ?", tenantId);
            case LOGO -> yes("SELECT COALESCE(logo_url, '') <> '' FROM tenants WHERE id = ?", tenantId);
            case BANK_ACCOUNT -> yes("SELECT COALESCE(bank_account, '') <> '' FROM tenants WHERE id = ?", tenantId);
            case INVITE_TEAM -> yes("SELECT (SELECT count(*) FROM users WHERE tenant_id = ? AND member_type <> 'WORKER') > 1 OR EXISTS (SELECT 1 FROM user_invitations WHERE tenant_id = ? AND status <> 'CANCELLED')", tenantId, tenantId);
            case IMPORT_PEOPLE -> yes("SELECT EXISTS (SELECT 1 FROM people_import_jobs WHERE tenant_id = ? AND status = 'DONE')", tenantId);
            case ROLES -> yes("SELECT EXISTS (SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id WHERE u.tenant_id = ? AND COALESCE(r.system_key, '') <> 'OWNER' AND r.name <> 'EMPLOYEE')"
                    + " OR EXISTS (SELECT 1 FROM user_invitations i JOIN roles r ON r.id = i.role_id WHERE i.tenant_id = ? AND i.status <> 'CANCELLED' AND COALESCE(r.system_key, '') <> 'OWNER' AND r.name <> 'EMPLOYEE')", tenantId, tenantId);
            case SINGLE_SIGN_ON -> yes("SELECT EXISTS (SELECT 1 FROM tenant_sso_settings WHERE tenant_id = ? AND enabled)", tenantId);
            default -> checks.containsKey(step.name()) && checks.get(step.name()).done(tenantId);
        };
    }

    /** Modules that are on trial or active, and the ones chosen at sign-up that billing has not switched on yet: that happens a moment after the sign-up. */
    private List<String> modules(UUID tenantId, Map<String, Row> rows) {
        Map<String, String> status = new LinkedHashMap<>();
        jdbc.query("SELECT module_key, status FROM tenant_modules WHERE tenant_id = ? ORDER BY activated_at", (rs, i) -> status.put(rs.getString(1), rs.getString(2)), tenantId);
        List<String> out = new ArrayList<>(rows.keySet().stream().filter(k -> k.startsWith("MODULE:")).map(k -> k.substring("MODULE:".length())).filter(m -> !status.containsKey(m) || live(status.get(m))).toList());
        Set<String> sold = Set.copyOf(jdbc.queryForList("SELECT key FROM module_catalogue WHERE kind = 'SOLD'", String.class));
        status.forEach((m, s) -> { if (live(s) && sold.contains(m) && !out.contains(m)) out.add(m); });
        return out;
    }

    private static boolean live(String status) { return "TRIAL".equals(status) || "ACTIVE".equals(status); }

    /** Everyone can invoice, so the first invoice is on every list, after the modules that were chosen. */
    private static List<String> withInvoicing(List<String> modules) {
        List<String> out = new ArrayList<>(modules.stream().filter(m -> !Set.of("invoicing", "crm", "catalogue").contains(m)).toList());
        out.add("invoicing");
        return out;
    }

    private SizeBand band(UUID tenantId) {
        return jdbc.queryForList("SELECT size_band FROM tenants WHERE id = ?", String.class, tenantId).stream().filter(java.util.Objects::nonNull).findFirst().flatMap(SizeBand::of).orElse(null);
    }

    private Map<String, Row> rows(UUID tenantId) {
        Map<String, Row> out = new LinkedHashMap<>();
        jdbc.query("SELECT item_key, state, state_at FROM onboarding_items WHERE tenant_id = ? ORDER BY created_at, item_key", (rs, i) -> {
            Timestamp at = rs.getTimestamp(3);
            return out.put(rs.getString(1), new Row(rs.getString(1), State.valueOf(rs.getString(2)), at == null ? null : at.toInstant()));
        }, tenantId);
        return out;
    }

    private void add(UUID tenantId, String key, Need need) {
        jdbc.update("INSERT INTO onboarding_items (tenant_id, item_key, module_key, requirement) VALUES (?, ?, ?, ?) ON CONFLICT (tenant_id, item_key) DO NOTHING",
                tenantId, key, key.startsWith("MODULE:") ? key.substring("MODULE:".length()) : null, need.name());
    }

    private boolean yes(String sql, Object... args) { return jdbc.queryForList(sql, Boolean.class, args).stream().anyMatch(Boolean.TRUE::equals); }

    private static HandyFlowException refused(String message) { return new HandyFlowException(message, HttpStatus.CONFLICT, "STEP_NOT_CHANGED"); }
}
