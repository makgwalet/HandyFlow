package za.co.handyflow.platform.identity.access;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.application.BillingFacade;
import za.co.handyflow.platform.identity.access.RoleAssignments.Assignment;
import za.co.handyflow.platform.identity.access.RoleAssignments.State;
import za.co.handyflow.platform.identity.application.internal.TokenPermissions;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Why somebody can or cannot do something, from the same tables that the token is made from. Without a permission: everything they can do, by application, each with the
 * role that gives it. With one: the six questions a request has to pass, answered one by one.
 */
@Service
@RequiredArgsConstructor
public class AccessExplanation {

    public enum Question { ACCOUNT, MEMBERSHIP, APPLICATION, ASSIGNMENT, SCOPE, MODULE_RULE }

    /** @param ok null: it depends on the record or the amount, and {@code detail} says how */
    public record Check(Question question, Boolean ok, String detail) {}

    /** One reason why: the role, who gave it, until when, up to which amount. */
    public record Source(UUID assignmentId, UUID roleId, String role, String givenBy, String reason, Instant from, Instant until, BigDecimal approvalLimit, List<RoleAssignments.Place> units) {}

    public record Right(String permission, String description, boolean sensitive, List<Source> because) {}

    public record Application(String key, String name, boolean onPlan, List<Right> rights) {}

    public record View(UUID personId, String person, String permission, Boolean allowed, List<Check> checks, List<Application> applications) {}

    private record Member(String name, String email, boolean confirmed, String status, Instant endsAt, String endedReason, boolean linked) {}

    private record Fact(String name, String description, String module, String sensitivity, boolean secondPerson, UUID role) {}

    private final JdbcTemplate jdbc;
    private final RoleAssignments assignments;
    private final TokenPermissions tokens;
    private final BillingFacade billing;
    private final Clock clock;

    @Transactional(readOnly = true)
    public View explain(TenantId tenant, UUID person, String permission) {
        List<Assignment> all = assignments.of(tenant, person);   // answers 404 for somebody else's person
        Member m = member(person);
        return permission == null || permission.isBlank() ? everything(tenant, person, m, all) : one(tenant, person, m, all, permission.trim());
    }

    private View everything(TenantId tenant, UUID person, Member m, List<Assignment> all) {
        List<Assignment> live = all.stream().filter(a -> a.state() == State.LIVE).toList();
        List<Fact> facts = open(m) && !live.isEmpty() ? facts("ra.membership_id = ? AND ra.revoked_at IS NULL", person) : List.of();
        Set<String> kept = tokens.forToken(tenant.getValue(), new HashSet<>(facts.stream().map(Fact::name).toList()));
        Map<String, Map<String, Right>> byModule = new LinkedHashMap<>();
        for (Fact f : facts) {
            if (!kept.contains(f.name())) continue;
            List<Source> because = live.stream().filter(a -> a.roleId().equals(f.role())).map(AccessExplanation::source).toList();
            if (because.isEmpty()) continue;
            Right r = byModule.computeIfAbsent(f.module(), k -> new LinkedHashMap<>()).computeIfAbsent(f.name(), k -> new Right(f.name(), f.description(), !"NORMAL".equals(f.sensitivity()), new ArrayList<>()));
            r.because().addAll(because);
        }
        Map<String, String> names = names();
        List<Application> out = byModule.entrySet().stream().map(e -> new Application(e.getKey(), name(names, e.getKey()), onPlan(tenant, names, e.getKey()), List.copyOf(e.getValue().values())))
                .sorted(java.util.Comparator.comparing(Application::name, String.CASE_INSENSITIVE_ORDER)).toList();
        return new View(person, m.name(), null, null, List.of(), out);
    }

    private View one(TenantId tenant, UUID person, Member m, List<Assignment> all, String permission) {
        List<Fact> facts = facts("p.name = ? AND r.tenant_id = ?", permission, tenant.getValue());
        Fact f = jdbc.query("SELECT name, description, module_key, sensitivity, requires_second_person FROM permissions WHERE name = ?",
                (rs, i) -> new Fact(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), null), permission).stream().findFirst()
                .orElseThrow(() -> RoleAssignments.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "There is no permission called " + permission));
        Set<UUID> giving = new HashSet<>(facts.stream().map(Fact::role).toList());
        List<Assignment> matching = all.stream().filter(a -> giving.contains(a.roleId())).toList(), live = matching.stream().filter(a -> a.state() == State.LIVE).toList();
        Map<String, String> names = names();
        boolean plan = onPlan(tenant, names, f.module()), passes = tokens.forToken(tenant.getValue(), Set.of(permission)).contains(permission);

        List<Check> checks = new ArrayList<>();
        checks.add(new Check(Question.ACCOUNT, true, m.email().endsWith(WorkerMembershipsImpl.NO_ADDRESS) ? "Staff number and PIN, on a registered phone" : m.email() + (m.confirmed() ? ", confirmed" : ", not confirmed yet") + (m.linked() ? ", one sign-in for all their companies" : "")));
        checks.add(new Check(Question.MEMBERSHIP, open(m), open(m) ? m.endsAt() == null ? "Active" : "Active until " + when(m.endsAt()) : m.endedReason() != null ? "Ended: " + m.endedReason() : "Not active"));
        checks.add(new Check(Question.APPLICATION, passes, name(names, f.module()) + (plan ? " is on the plan" : passes ? " is not on the plan. It still opens, because the plan is not enforced for it" : " is not on the plan")));
        checks.add(new Check(Question.ASSIGNMENT, !live.isEmpty(), live.isEmpty() ? nobodyGives(matching, facts) : String.join("; ", live.stream().map(AccessExplanation::line).toList())));
        checks.add(scope(live));
        BigDecimal limit = live.isEmpty() || live.stream().anyMatch(a -> a.approvalLimit() == null) ? null : live.stream().map(Assignment::approvalLimit).max(BigDecimal::compareTo).orElse(null);
        List<String> rules = new ArrayList<>();
        if (limit != null) rules.add("Up to R " + limit.toPlainString() + " where the application checks limits");
        if (f.secondPerson()) rules.add("Not for something they made themselves, unless nobody else can do it");
        checks.add(new Check(Question.MODULE_RULE, rules.isEmpty() ? Boolean.TRUE : null, rules.isEmpty() ? "No extra rule known here. The application may have one for special records" : String.join(". ", rules)));

        boolean allowed = checks.stream().noneMatch(c -> Boolean.FALSE.equals(c.ok()));
        List<Application> why = live.isEmpty() ? List.of() : List.of(new Application(f.module(), name(names, f.module()), plan,
                List.of(new Right(f.name(), f.description(), !"NORMAL".equals(f.sensitivity()), live.stream().map(AccessExplanation::source).toList()))));
        return new View(person, m.name(), permission, allowed, checks, why);
    }

    /** One role for the whole company is enough; otherwise the places of all roles together. The application's own limits, such as Fuel's depots, come on top. */
    private static Check scope(List<Assignment> live) {
        if (live.isEmpty()) return new Check(Question.SCOPE, null, "Depends on the role");
        if (live.stream().anyMatch(a -> a.units() == null)) return new Check(Question.SCOPE, true, "The whole company, unless the application limits them itself");
        List<String> places = live.stream().flatMap(a -> a.units().stream()).map(RoleAssignments.Place::name).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        return places.isEmpty() ? new Check(Question.SCOPE, false, "Nowhere: the role is limited to places, and none is left") : new Check(Question.SCOPE, null, "Only in " + String.join(", ", places) + " and what belongs to it");
    }

    /** Says what would give it, or what gave it once: that is usually the next question. */
    private static String nobodyGives(List<Assignment> matching, List<Fact> facts) {
        for (Assignment a : matching) if (a.state() == State.PLANNED) return a.role() + " gives it from " + when(a.from());
        for (Assignment a : matching) if (a.state() == State.ENDED) return a.role() + " gave it until " + when(a.until());
        for (Assignment a : matching) if (a.state() == State.TAKEN) return a.role() + " gave it until " + when(a.takenAt()) + (a.takenReason() == null ? "" : ", taken away: " + a.takenReason());
        List<String> roles = facts.stream().map(Fact::description).distinct().sorted().limit(5).toList();
        return roles.isEmpty() ? "No role of this company gives it" : "None of their roles gives it. These do: " + String.join(", ", roles);
    }

    private static String line(Assignment a) {
        return a.role() + (a.givenByName() == null ? "" : ", given by " + a.givenByName()) + " on " + when(a.givenAt()) + (a.until() == null ? "" : ", until " + when(a.until())) + (a.reason() == null ? "" : " (" + a.reason() + ")");
    }

    private static Source source(Assignment a) { return new Source(a.id(), a.roleId(), a.role(), a.givenByName(), a.reason(), a.from(), a.until(), a.approvalLimit(), a.units()); }

    private static String when(Instant i) { return BusinessTime.businessDateOf(BusinessTime.DEFAULT_ZONE, i).toString(); }

    private boolean open(Member m) { return "ACTIVE".equals(m.status()) && (m.endsAt() == null || m.endsAt().isAfter(clock.instant())); }

    private boolean onPlan(TenantId tenant, Map<String, String> sold, String module) { return !sold.containsKey(module) || billing.holdsModule(tenant, module); }

    /** Names of what is sold. Anything else, such as people and settings, comes with every plan. */
    private Map<String, String> names() {
        Map<String, String> out = new LinkedHashMap<>();
        jdbc.query("SELECT key, name FROM module_catalogue WHERE kind = 'SOLD' OR key = 'invoicing'", (rs, i) -> out.put(rs.getString(1), rs.getString(2)));
        return out;
    }

    private static String name(Map<String, String> names, String module) {
        if (names.containsKey(module)) return names.get(module);
        if (module == null || "core".equals(module) || "unassigned".equals(module) || "platform".equals(module)) return "People and settings";
        String s = module.replace('_', ' ').replace('-', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** With a permission named, {@code description} carries the name of the role. */
    private List<Fact> facts(String where, Object... args) {
        boolean ofPerson = where.startsWith("ra.");
        return jdbc.query("SELECT DISTINCT p.name, " + (ofPerson ? "p.description" : "r.name") + ", p.module_key, p.sensitivity, p.requires_second_person, r.id FROM roles r JOIN role_permissions rp ON rp.role_id = r.id JOIN permissions p ON p.id = rp.permission_id"
                        + (ofPerson ? " JOIN role_assignments ra ON ra.role_id = r.id" : "") + " WHERE " + where + " ORDER BY 1, 2",
                (rs, i) -> new Fact(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getObject(6, UUID.class)), args);
    }

    private Member member(UUID person) {
        return jdbc.query("SELECT trim(first_name || ' ' || last_name), email, email_verified, status, ends_at, ended_reason, account_id IS NOT NULL FROM users WHERE id = ?", (rs, i) -> {
            Timestamp e = rs.getTimestamp(5);
            return new Member(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), e == null ? null : e.toInstant(), rs.getString(6), rs.getBoolean(7));
        }, person).get(0);
    }
}
