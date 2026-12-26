package za.co.handyflow.platform.identity.access;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.application.internal.AccessAuditService;
import za.co.handyflow.platform.identity.application.internal.GrantCeiling;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.MembershipVersions;
import za.co.handyflow.platform.shared.ScopeFilter;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TierLimitGate;
import za.co.handyflow.platform.shared.TokenVersions;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Who holds which role: given by whom, why, from when until when, and up to which amount. Lines are closed, never deleted, so the history stays.
 * <p>
 * Rules for whoever gives, changes or takes a role: not one's own, nothing above one's own rights, nobody who has more rights than oneself, and for the Owner role only
 * an Owner. A company always keeps an Owner; the database checks that as well.
 */
@Service
@RequiredArgsConstructor
public class RoleAssignments {

    public enum State { LIVE, PLANNED, ENDED, TAKEN }

    public record Assignment(UUID id, UUID roleId, String role, String systemKey, String moduleKey, State state, UUID givenBy, String givenByName, Instant givenAt, String reason,
                             Instant from, Instant until, BigDecimal approvalLimit, Instant takenAt, String takenByName, String takenReason, List<Place> units) {}

    /** A branch, department, team or site that a role is limited to. */
    public record Place(UUID id, String name) {}

    /** @param from null: now @param until null: no end @param approvalLimit null: no limit @param unitIds null or empty: the whole company */
    public record Give(UUID roleId, String reason, Instant from, Instant until, BigDecimal approvalLimit, List<UUID> unitIds) {
        public Give(UUID roleId, String reason, Instant from, Instant until, BigDecimal approvalLimit) { this(roleId, reason, from, until, approvalLimit, null); }
    }

    private record Role(UUID id, String name, String systemKey, Set<String> permissions) {}

    private final JdbcTemplate jdbc;
    private final AccessAuditService audit;
    private final MembershipVersions versions;
    private final TokenVersions tokens;
    private final ScopeFilter scopes;
    private final Clock clock;
    private final org.springframework.beans.factory.ObjectProvider<TierLimitGate> tiers;

    private static final String LINES = """
            SELECT a.id, a.role_id, r.name, r.system_key, r.module_key, a.granted_by, trim(g.first_name || ' ' || g.last_name) AS giver, a.granted_at, a.reason, a.starts_at, a.ends_at, a.approval_limit,
                   a.scope, a.revoked_at, trim(t.first_name || ' ' || t.last_name) AS taker, a.revoke_reason
              FROM role_assignments a JOIN roles r ON r.id = a.role_id LEFT JOIN users g ON g.id = a.granted_by AND g.tenant_id = a.tenant_id LEFT JOIN users t ON t.id = a.revoked_by AND t.tenant_id = a.tenant_id
             WHERE a.tenant_id = ? AND a.membership_id = ?""";

    /** Live and planned ones first, then what was. */
    @Transactional(readOnly = true)
    public List<Assignment> of(TenantId tenant, UUID person) {
        person(tenant, person);
        return jdbc.query(LINES + " ORDER BY (a.revoked_at IS NOT NULL), a.starts_at DESC, r.name", (rs, i) -> read(rs), tenant.getValue(), person);
    }

    @Transactional
    public Assignment give(TenantId tenant, UUID by, UUID person, Give g) {
        String reason = reason(g.reason());
        Role role = role(tenant, g.roleId());
        mayChange(tenant, by, person, role);
        Instant now = clock.instant(), from = g.from() == null || g.from().isBefore(now) ? now : g.from();
        dates(role, from, g.until(), now);
        limit(g.approvalLimit());
        Set<UUID> units = places(tenant, by, role, g.unitIds());
        Assignment open = jdbc.query(LINES + " AND a.role_id = ? AND a.revoked_at IS NULL", (rs, i) -> read(rs), tenant.getValue(), person, role.id()).stream().findFirst().orElse(null);
        if (open != null && open.state() != State.ENDED) throw refuse(HttpStatus.CONFLICT, "ROLE_HELD_ALREADY", "They hold " + role.name() + " already. Change its dates or its limit instead.");
        TierLimitGate gate = tiers == null ? null : tiers.getIfAvailable();
        if (gate != null) gate.requireRoomForRoleChange(tenant, person, role.id());
        if (open != null) jdbc.update("UPDATE role_assignments SET revoked_at = ends_at, revoke_reason = 'Ran out' WHERE id = ?", open.id());
        UUID id = UUID.randomUUID();
        // An immediate start is the database's own moment, so that a token made from now on is newer than it.
        jdbc.update("INSERT INTO role_assignments (id, tenant_id, membership_id, role_id, granted_by, reason, starts_at, ends_at, approval_limit, scope) VALUES (?, ?, ?, ?, ?, ?, COALESCE(?::timestamptz, now()), ?, ?, ?)",
                id, tenant.getValue(), person, role.id(), by, reason, from.equals(now) ? null : Timestamp.from(from), g.until() == null ? null : Timestamp.from(g.until()), g.approvalLimit(), units.isEmpty() ? "ALL" : "UNITS");
        limitTo(tenant, id, units);
        changed(tenant, person, "ROLE_GIVEN", null, facts(role.name(), from, g.until(), g.approvalLimit(), reason, one(tenant, person, id).units()));
        return one(tenant, person, id);
    }

    @Transactional
    public Assignment change(TenantId tenant, UUID by, UUID person, UUID assignment, Instant until, BigDecimal approvalLimit, String why) { return change(tenant, by, person, assignment, until, approvalLimit, null, why); }

    /** New end date, limit and places; all as given, so null takes one away. */
    @Transactional
    public Assignment change(TenantId tenant, UUID by, UUID person, UUID assignment, Instant until, BigDecimal approvalLimit, List<UUID> unitIds, String why) {
        String reason = reason(why);
        Assignment a = open(tenant, person, assignment);
        Role role = role(tenant, a.roleId());
        mayChange(tenant, by, person, role);
        dates(role, a.from(), until, clock.instant());
        limit(approvalLimit);
        Set<UUID> units = places(tenant, by, role, unitIds);
        jdbc.update("UPDATE role_assignments SET ends_at = ?, approval_limit = ?, scope = ? WHERE id = ? AND tenant_id = ?", until == null ? null : Timestamp.from(until), approvalLimit, units.isEmpty() ? "ALL" : "UNITS", assignment, tenant.getValue());
        limitTo(tenant, assignment, units);
        changed(tenant, person, "ROLE_TERMS_CHANGED", facts(role.name(), a.from(), a.until(), a.approvalLimit(), a.reason(), a.units()), facts(role.name(), a.from(), until, approvalLimit, reason, one(tenant, person, assignment).units()));
        return one(tenant, person, assignment);
    }

    @Transactional
    public void take(TenantId tenant, UUID by, UUID person, UUID assignment, String why) {
        String reason = reason(why);
        Assignment a = open(tenant, person, assignment);
        Role role = role(tenant, a.roleId());
        mayChange(tenant, by, person, role);
        if (SystemRoles.OWNER.equals(role.systemKey())) requireAnotherOwner(tenant, person);
        jdbc.update("UPDATE role_assignments SET revoked_at = now(), revoked_by = ?, revoke_reason = ? WHERE id = ? AND tenant_id = ?", by, reason, assignment, tenant.getValue());
        changed(tenant, person, "ROLE_TAKEN", facts(role.name(), a.from(), a.until(), a.approvalLimit(), a.reason(), a.units()), Map.of("reason", reason));
    }

    // ── Owners ──────────────────────────────────────────────────────────────────────────────────────────────────────

    private static final String OWNERS = """
            SELECT u.id FROM role_assignments a JOIN roles r ON r.id = a.role_id AND r.system_key = 'OWNER' JOIN users u ON u.id = a.membership_id
             WHERE a.tenant_id = ? AND a.revoked_at IS NULL AND u.status = 'ACTIVE' AND u.ends_at IS NULL""";

    @Transactional(readOnly = true)
    public boolean isOwner(TenantId tenant, UUID person) { return jdbc.queryForList(OWNERS, UUID.class, tenant.getValue()).contains(person); }

    @Transactional(readOnly = true)
    public boolean isOnlyOwner(TenantId tenant, UUID person) { return Set.copyOf(jdbc.queryForList(OWNERS, UUID.class, tenant.getValue())).equals(Set.of(person)); }

    public void requireAnotherOwner(TenantId tenant, UUID person) {
        if (isOnlyOwner(tenant, person)) throw refuse(HttpStatus.CONFLICT, "LAST_OWNER", "They are the only Owner. Make somebody else an Owner first.");
    }

    /** An administrator does not decide about an Owner, and does not make one. */
    public void requireOwnerFor(TenantId tenant, UUID by, UUID person, String systemKey) {
        if ((SystemRoles.ownersOnly(systemKey) || person != null && isOwner(tenant, person)) && !isOwner(tenant, by))
            throw refuse(HttpStatus.FORBIDDEN, "OWNER_ONLY", person != null && isOwner(tenant, person) ? "Only an Owner can change the access of an Owner." : "Only an Owner can give or take this role.");
    }

    // ── For code that writes roles through JPA ──────────────────────────────────────────────────────────────────────

    /** Until the end of this transaction, roles written through user_roles are recorded as given or taken by this person for this reason. */
    public void because(UUID by, String reason) {
        jdbc.queryForList("SELECT set_config('handyflow.giver', ?, true) || set_config('handyflow.reason', ?, true)", String.class, by == null ? "" : by.toString(), reason == null ? "" : reason);
    }

    /** Forgets what is cached about this person's access, here and once the transaction is through. */
    public void accessChanged(UUID person) { versions.forget(person); }

    // ── Rules ───────────────────────────────────────────────────────────────────────────────────────────────────────

    private void mayChange(TenantId tenant, UUID by, UUID person, Role role) {
        person(tenant, person);
        if (person.equals(by)) throw refuse(HttpStatus.FORBIDDEN, GrantCeiling.CODE, "You cannot change your own roles. Ask another administrator.");
        requireOwnerFor(tenant, by, person, role.systemKey());
        Set<String> mine = GrantCeiling.callerAuthorities();
        GrantCeiling.assertWithin(mine, role.permissions(), "give or take the role " + role.name());
        GrantCeiling.assertWithin(mine, rights(person), "change the roles of someone who has more access than you");
    }

    private Set<String> rights(UUID person) {
        return Set.copyOf(jdbc.queryForList("SELECT DISTINCT p.name FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = ?", String.class, person));
    }

    private static void dates(Role role, Instant from, Instant until, Instant now) {
        if (until == null) return;
        if (SystemRoles.OWNER.equals(role.systemKey())) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "OWNER_HAS_NO_END", "The Owner role has no end date.");
        if (!until.isAfter(from) || !until.isAfter(now)) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "DATES_WRONG", "The end must be later than the start and later than now.");
    }

    /** Empty for the whole company. Whoever gives a role covers what they give: somebody limited to Durban gives roles in Durban only. */
    private Set<UUID> places(TenantId tenant, UUID by, Role role, List<UUID> asked) {
        Set<UUID> units = asked == null ? Set.of() : new java.util.LinkedHashSet<>(asked);
        if (!units.isEmpty()) {
            if (SystemRoles.OWNER.equals(role.systemKey())) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "OWNER_HAS_NO_LIMIT", "The Owner role covers the whole company.");
            Set<UUID> known = Set.copyOf(jdbc.queryForList("SELECT id FROM org_units WHERE tenant_id = ?", UUID.class, tenant.getValue()));
            if (!known.containsAll(units)) throw refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Branch or site not found");
        }
        Set<UUID> mine = scopes.units(tenant, by, "core");
        if (mine != null && (units.isEmpty() || !mine.containsAll(units))) throw refuse(HttpStatus.FORBIDDEN, GrantCeiling.CODE, "Your own access is limited to some branches or sites, so you can only give roles there.");
        return units;
    }

    private void limitTo(TenantId tenant, UUID assignment, Set<UUID> units) {
        jdbc.update("DELETE FROM assignment_scopes WHERE assignment_id = ?", assignment);
        for (UUID u : units) jdbc.update("INSERT INTO assignment_scopes (assignment_id, tenant_id, org_unit_id) VALUES (?, ?, ?)", assignment, tenant.getValue(), u);
    }

    private static void limit(BigDecimal l) {
        if (l != null && (l.signum() < 0 || l.precision() - l.scale() > 12)) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "LIMIT_WRONG", "Enter the approval limit in rand, zero or more.");
    }

    static String reason(String r) {
        String s = r == null ? "" : r.trim();
        if (s.isEmpty()) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "REASON_REQUIRED", "Say why, in a few words. It is kept in the history.");
        return s.length() > 500 ? s.substring(0, 500) : s;
    }

    private void person(TenantId tenant, UUID person) {
        if (jdbc.queryForList("SELECT 1 FROM users WHERE id = ? AND tenant_id = ?", Integer.class, person, tenant.getValue()).isEmpty()) throw refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Person not found");
    }

    private Role role(TenantId tenant, UUID id) {
        return jdbc.query("SELECT r.id, r.name, r.system_key FROM roles r WHERE r.id = ? AND r.tenant_id = ?",
                (rs, i) -> new Role(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        new TreeSet<>(jdbc.queryForList("SELECT p.name FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = ?", String.class, id))),
                id, tenant.getValue()).stream().findFirst().orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Role not found"));
    }

    private Assignment open(TenantId tenant, UUID person, UUID id) {
        Assignment a = one(tenant, person, id);
        if (a.state() == State.TAKEN || a.state() == State.ENDED) throw refuse(HttpStatus.CONFLICT, "ALREADY_ENDED", "This has ended already.");
        return a;
    }

    private Assignment one(TenantId tenant, UUID person, UUID id) {
        return jdbc.query(LINES + " AND a.id = ?", (rs, i) -> read(rs), tenant.getValue(), person, id).stream().findFirst().orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Assignment not found"));
    }

    private Assignment read(ResultSet rs) throws SQLException {
        Instant from = rs.getTimestamp("starts_at").toInstant(), until = instant(rs.getTimestamp("ends_at")), taken = instant(rs.getTimestamp("revoked_at")), now = clock.instant();
        // A start at this very moment may be a hair ahead of the clock of this server.
        State state = taken != null ? State.TAKEN : until != null && !until.isAfter(now) ? State.ENDED : from.isAfter(now.plusSeconds(5)) ? State.PLANNED : State.LIVE;
        return new Assignment(rs.getObject("id", UUID.class), rs.getObject("role_id", UUID.class), rs.getString("name"), rs.getString("system_key"), rs.getString("module_key"), state,
                rs.getObject("granted_by", UUID.class), rs.getString("giver"), rs.getTimestamp("granted_at").toInstant(), rs.getString("reason"), from, until, rs.getBigDecimal("approval_limit"),
                taken, rs.getString("taker"), rs.getString("revoke_reason"), "ALL".equals(rs.getString("scope")) ? null : placesOf(rs.getObject("id", UUID.class)));
    }

    private List<Place> placesOf(UUID assignment) {
        return jdbc.query("SELECT o.id, o.name FROM assignment_scopes s JOIN org_units o ON o.id = s.org_unit_id WHERE s.assignment_id = ? ORDER BY lower(o.name)", (rs, i) -> new Place(rs.getObject(1, UUID.class), rs.getString(2)), assignment);
    }

    private void changed(TenantId tenant, UUID person, String action, Map<String, Object> before, Map<String, ?> after) {
        accessChanged(person);
        tokens.bump(tenant.getValue());
        String who = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, person);
        audit.record(tenant, action, "USER", person, who, before, after);
    }

    private static Map<String, Object> facts(String role, Instant from, Instant until, BigDecimal limit, String reason, List<Place> units) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("from", from.toString());
        if (until != null) m.put("until", until.toString());
        if (limit != null) m.put("approvalLimit", limit.toPlainString());
        if (units != null) m.put("onlyIn", units.stream().map(Place::name).toList());
        if (reason != null) m.put("reason", reason);
        return m;
    }

    private static Instant instant(Timestamp t) { return t == null ? null : t.toInstant(); }

    static HandyFlowException refuse(HttpStatus status, String code, String message) { return new HandyFlowException(message, status, code); }
}
