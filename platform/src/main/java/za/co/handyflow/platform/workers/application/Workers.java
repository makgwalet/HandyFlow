package za.co.handyflow.platform.workers.application;

import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.ListPages;
import za.co.handyflow.platform.shared.ListPage;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.EmployeeSummary;
import za.co.handyflow.platform.hr.application.HrFacade;
import za.co.handyflow.platform.identity.WorkerMemberships;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.WorkerApp;
import za.co.handyflow.platform.shared.WorkerApps;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What a supervisor does: add workers, hand out codes and PINs, block a phone, and set how long phones may work alone. */
@Service
@RequiredArgsConstructor
public class Workers {

    @Autowired(required = false)
    private ListPages pages;

    public enum Status { ACTIVE, PAUSED, ENDED }

    /** @param webToo the person also signs in on the web, so they hold a seat and are not counted as a worker */
    public record Worker(UUID id, UUID employeeId, String name, String staffNo, String phone, Status status, Instant endsAt, boolean webToo, List<String> apps, boolean pinToChoose, Instant pinLockedUntil, int phones, String lastDay) {}

    public record Device(UUID id, String app, String name, String model, boolean shared, String person, Instant activatedAt, Instant lastSeenAt, Instant revokedAt, String revokeReason) {}

    /** Shown once. @param pin null when the person has one already */
    public record Handover(UUID workerId, String staffNo, String pin, Code code) {}

    public record Code(String code, Instant expiresAt, String app) {}

    /** @param staffNo null: the number in HR @param phone null: the one in HR @param unitIds empty: the whole company */
    public record Add(UUID employeeId, String app, String staffNo, String phone, List<UUID> unitIds, Instant endsAt) {}

    public record AppName(String key, String name, String moduleKey) {}
    public record Candidate(UUID employeeId, String name, String employeeNumber, String jobTitle, String phone) {}
    public record Settings(int offlineHours, int most) {}

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final WorkerMemberships members;
    private final WorkerSignIn signIn;
    private final WorkerApps apps;
    private final HrFacade hr;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    // ── Reading ─────────────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Worker> list(TenantId tenant) { return rows("", tenant.getValue()); }

    /** {@link #list}, one page at a time. */
    public ListPage<Worker> page(TenantId tenant, ListRequest ask) {
        return pages.page(ListQuery.of("workers", tenant).id("r.membership_id").join("JOIN users u ON u.id = r.membership_id").and("r.left_at IS NULL")
                        .search("u.first_name || ' ' || u.last_name", "r.staff_no", "r.phone")
                        .by("lastName", ListQuery.Key.text("lower(u.last_name)"), ListQuery.Key.text("lower(u.first_name)")).by("staffNo", ListQuery.Key.text("COALESCE(r.staff_no, '')")).newest("createdAt", ListQuery.Key.instant("r.created_at")),
                ask, ids -> rows(" AND w.membership_id = ANY(string_to_array(?, ',')::uuid[])", tenant.getValue(), ListQuery.joined(ids)), Worker::membershipId, found -> found);
    }

    private List<Worker> rows(String limit, Object... values) {
        Instant now = clock.instant();
        return jdbc.query("""
                SELECT w.membership_id, w.employee_id, trim(u.first_name || ' ' || u.last_name), w.staff_no, w.phone, u.status, u.ends_at, u.member_type <> 'WORKER', w.pin_must_change, w.pin_locked_until,
                       ARRAY(SELECT a.app::text FROM worker_apps a WHERE a.membership_id = w.membership_id ORDER BY 1),
                       (SELECT count(*)::int FROM worker_devices d WHERE d.membership_id = w.membership_id AND d.revoked_at IS NULL), (SELECT max(day)::text FROM worker_activity_days x WHERE x.tenant_id = w.tenant_id AND x.membership_id = w.membership_id)
                  FROM workers w JOIN users u ON u.id = w.membership_id WHERE w.tenant_id = ? AND w.left_at IS NULL""" + limit + " ORDER BY lower(u.last_name), lower(u.first_name)", (rs, i) -> {
            Instant ends = at(rs.getTimestamp(7)), locked = at(rs.getTimestamp(10));
            boolean over = ends != null && !ends.isAfter(now);
            return new Worker(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), over ? Status.ENDED : "ACTIVE".equals(rs.getString(6)) ? Status.ACTIVE : Status.PAUSED, ends, rs.getBoolean(8),
                    List.of((String[]) rs.getArray(11).getArray()), rs.getBoolean(9), locked != null && locked.isAfter(now) ? locked : null, rs.getInt(12), rs.getString(13));
        }, values);
    }

    @Transactional(readOnly = true)
    public List<Device> devices(TenantId tenant) {
        return jdbc.query("SELECT d.id, d.app, d.name, d.model, d.membership_id IS NULL, trim(u.first_name || ' ' || u.last_name), d.activated_at, d.last_seen_at, d.revoked_at, d.revoke_reason FROM worker_devices d LEFT JOIN users u ON u.id = d.membership_id WHERE d.tenant_id = ? ORDER BY (d.revoked_at IS NOT NULL), d.last_seen_at DESC LIMIT 500",
                (rs, i) -> new Device(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getString(6), at(rs.getTimestamp(7)), at(rs.getTimestamp(8)), at(rs.getTimestamp(9)), rs.getString(10)), tenant.getValue());
    }

    public List<AppName> apps() { return apps.all().stream().map(a -> new AppName(a.key(), a.name(), a.moduleKey())).toList(); }

    /** Employees who are not workers yet. Names and numbers only. */
    @Transactional(readOnly = true)
    public List<Candidate> candidates(TenantId tenant) {
        Set<UUID> taken = new HashSet<>(jdbc.queryForList("SELECT w.employee_id FROM workers w JOIN users u ON u.id = w.membership_id WHERE w.tenant_id = ? AND w.left_at IS NULL AND (u.member_type <> 'WORKER' OR u.ends_at IS NULL OR u.ends_at > now())", UUID.class, tenant.getValue()));
        return hr.activeEmployees(tenant).stream().filter(e -> !taken.contains(e.id())).map(e -> new Candidate(e.id(), e.fullName(), e.employeeNumber(), e.jobTitle(), e.phone())).toList();
    }

    // ── Workers ─────────────────────────────────────────────────────────────────────────────────────────────────────

    /** The person comes from HR. Somebody who signs in on the web already keeps that membership and gets a PIN beside it. */
    @Transactional
    public Handover add(TenantId tenant, UUID by, Add a) {
        WorkerApp app = app(a.app());
        EmployeeSummary e = a.employeeId() == null ? null : hr.findLinkedEmployee(tenant, a.employeeId()).orElse(null);
        if (e == null) throw refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Employee not found");
        if ("TERMINATED".equals(e.status())) throw refuse(HttpStatus.CONFLICT, "EMPLOYMENT_ENDED", e.fullName() + " does not work here any more.");
        UUID before = jdbc.queryForList("SELECT membership_id FROM workers WHERE tenant_id = ? AND employee_id = ? AND left_at IS NULL FOR UPDATE", UUID.class, tenant.getValue(), e.id()).stream().findFirst().orElse(null);
        WorkerMemberships.State was = before == null ? null : members.of(before);
        // An ended membership is final. Somebody who comes back gets a new one, and what they did before stays with the old one.
        boolean back = was != null && was.worker() && !was.open() && was.endedAt() != null && !was.endedAt().isAfter(clock.instant());
        if (back) jdbc.update("UPDATE workers SET left_at = ? WHERE membership_id = ?", Timestamp.from(clock.instant()), before);
        else if (before != null) throw refuse(HttpStatus.CONFLICT, "ALREADY_EXISTS", e.fullName() + " is a field worker already. Give them the app instead.");
        if (a.endsAt() != null && !a.endsAt().isAfter(clock.instant())) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "DATES_WRONG", "The last day must be later than today.");
        String staffNo = (blank(a.staffNo()) ? e.employeeNumber() : a.staffNo()).trim(), phone = WorkerRules.phone(blank(a.phone()) ? e.phone() : a.phone());
        if (staffNo.isEmpty() || staffNo.length() > 30) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "STAFF_NO_WRONG", "A staff number has 1 to 30 characters.");
        if (!blank(a.phone()) && phone == null) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "PHONE_WRONG", "Enter the phone number as 082 123 4567 or with the country code.");
        if (!jdbc.queryForList("SELECT 1 FROM workers WHERE tenant_id = ? AND left_at IS NULL AND upper(staff_no) = upper(?)", Integer.class, tenant.getValue(), staffNo).isEmpty()) throw refuse(HttpStatus.CONFLICT, "STAFF_NO_TAKEN", "Another worker has the staff number " + staffNo + ".");

        UUID member = back && before.equals(e.userId()) ? null : e.userId();
        if (member == null) {
            member = members.create(tenant, e.firstName(), e.lastName(), phone, e.jobTitle(), a.endsAt());
            hr.linkSignIn(tenant, e.id(), member, by);
        } else if (!members.of(member).open()) throw refuse(HttpStatus.CONFLICT, "ACCESS_ENDED", "The sign-in of " + e.fullName() + " is closed. Open it again on the Team page first.");
        String pin = WorkerRules.newPin(random);
        jdbc.update("INSERT INTO workers (membership_id, tenant_id, employee_id, staff_no, phone, pin_hash, created_by) VALUES (?, ?, ?, ?, ?, ?, ?)", member, tenant.getValue(), e.id(), staffNo, phone, encoder.encode(pin), by);
        members.record(tenant, by, null, "WORKER_ADDED", "USER", member, e.fullName(), Map.of("staffNo", staffNo, "app", app.key()));
        giveApp(tenant, by, member, app, a.unitIds(), a.endsAt());
        return new Handover(member, staffNo, pin, code(tenant, by, app, member, e.fullName()));
    }

    /** Another app for somebody who is a worker already. */
    @Transactional
    public Code addApp(TenantId tenant, UUID by, UUID worker, String app, List<UUID> unitIds) {
        WorkerApp a = app(app);
        String name = name(tenant, worker);
        if (signIn.hasApp(worker, a.key())) throw refuse(HttpStatus.CONFLICT, "ALREADY_EXISTS", name + " has this app already.");
        giveApp(tenant, by, worker, a, unitIds, null);
        return code(tenant, by, a, worker, name);
    }

    @Transactional
    public void removeApp(TenantId tenant, UUID by, UUID worker, String app, String reason) {
        String name = name(tenant, worker);
        if (jdbc.update("DELETE FROM worker_apps WHERE membership_id = ? AND app = ?", worker, app) == 0) throw refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "They do not have this app.");
        members.takeApp(tenant, by, worker, app, reason(reason));
        signIn.endSessions("membership_id = ? AND app = ?", "App taken away", clock.instant(), worker, app);
        members.record(tenant, by, null, "WORKER_APP_REMOVED", "USER", worker, name, Map.of("app", app, "reason", reason(reason)));
    }

    /** For somebody who forgot it. All their sessions end, because nobody knows who had the old one. */
    @Transactional
    public String resetPin(TenantId tenant, UUID by, UUID worker) {
        String name = name(tenant, worker), pin = WorkerRules.newPin(random);
        if (worker.equals(by)) throw refuse(HttpStatus.FORBIDDEN, "NOT_YOURSELF", "You cannot reset your own PIN here. Change it in the app, or ask another supervisor.");
        jdbc.update("UPDATE workers SET pin_hash = ?, pin_must_change = TRUE, pin_set_at = ?, pin_failures = 0, pin_locked_until = NULL WHERE membership_id = ?", encoder.encode(pin), Timestamp.from(clock.instant()), worker);
        signIn.endSessions("membership_id = ?", "New PIN from the supervisor", clock.instant(), worker);
        members.record(tenant, by, null, "WORKER_PIN_RESET", "USER", worker, name, Map.of());
        return pin;
    }

    // ── Phones ──────────────────────────────────────────────────────────────────────────────────────────────────────

    /** A code for the phone of one worker. The phone they have now works until the new one is registered. */
    @Transactional
    public Code codeFor(TenantId tenant, UUID by, UUID worker, String app) {
        String name = name(tenant, worker);
        WorkerApp a = app(app);
        if (!signIn.hasApp(worker, a.key())) throw refuse(HttpStatus.CONFLICT, "APP_NOT_ALLOWED", name + " does not have this app.");
        return code(tenant, by, a, worker, name);
    }

    /** A code for a phone that several people use, each with their own PIN. */
    @Transactional
    public Code codeForShared(TenantId tenant, UUID by, String app, String deviceName) {
        if (blank(deviceName) || deviceName.trim().length() > 100) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "NAME_WRONG", "Give the phone a name, for example Durban depot 1.");
        return code(tenant, by, app(app), null, deviceName.trim());
    }

    @Transactional
    public void revoke(TenantId tenant, UUID by, UUID device, String why) {
        String reason = reason(why);
        String name = jdbc.queryForList("SELECT name FROM worker_devices WHERE id = ? AND tenant_id = ?", String.class, device, tenant.getValue()).stream().findFirst().orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Phone not found"));
        if (signIn.revoke(tenant.getValue(), device, by, reason, clock.instant())) members.record(tenant, by, null, "WORKER_DEVICE_REVOKED", "WORKER_DEVICE", device, name, Map.of("reason", reason));
    }

    private Code code(TenantId tenant, UUID by, WorkerApp app, UUID worker, String name) {
        Instant now = clock.instant(), until = now.plus(WorkerRules.CODE_LIFE);
        // The one before, for the same person or the same shared phone, stops working.
        jdbc.update("UPDATE worker_activation_codes SET expires_at = ? WHERE tenant_id = ? AND app = ? AND membership_id IS NOT DISTINCT FROM ?::uuid AND device_name = ? AND used_at IS NULL AND expires_at > ?", Timestamp.from(now), tenant.getValue(), app.key(), worker, name, Timestamp.from(now));
        String code = WorkerRules.newCode(random);
        jdbc.update("INSERT INTO worker_activation_codes (tenant_id, app, membership_id, device_name, code_hash, expires_at, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                tenant.getValue(), app.key(), worker, name, WorkerRules.sha256(code), Timestamp.from(until), by, Timestamp.from(now));
        members.record(tenant, by, null, "WORKER_CODE_ISSUED", worker == null ? "WORKER_DEVICE" : "USER", worker, name, Map.of("app", app.key()));
        return new Code(code.substring(0, 4) + "-" + code.substring(4), until, app.key());
    }

    // ── Settings ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenant) { return new Settings(signIn.offlineHours(tenant.getValue()), WorkerRules.MOST_OFFLINE_HOURS); }

    /** Reaches a phone when it is next in contact. */
    @Transactional
    public Settings saveSettings(TenantId tenant, UUID by, int offlineHours) {
        if (offlineHours < 1 || offlineHours > WorkerRules.MOST_OFFLINE_HOURS) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "HOURS_WRONG", "Choose between 1 and " + WorkerRules.MOST_OFFLINE_HOURS + " hours.");
        int before = signIn.offlineHours(tenant.getValue());
        jdbc.update("INSERT INTO worker_settings (tenant_id, offline_hours, updated_by) VALUES (?, ?, ?) ON CONFLICT (tenant_id) DO UPDATE SET offline_hours = EXCLUDED.offline_hours, updated_by = EXCLUDED.updated_by, updated_at = now()", tenant.getValue(), offlineHours, by);
        members.record(tenant, by, null, "WORKER_SETTINGS_CHANGED", "TENANT", tenant.getValue(), "Offline limit", Map.of("before", before, "after", offlineHours));
        return settings(tenant);
    }

    // ── Parts ───────────────────────────────────────────────────────────────────────────────────────────────────────

    private void giveApp(TenantId tenant, UUID by, UUID worker, WorkerApp app, List<UUID> unitIds, Instant until) {
        jdbc.update("INSERT INTO worker_apps (tenant_id, membership_id, app, added_by) VALUES (?, ?, ?, ?)", tenant.getValue(), worker, app.key(), by);
        // A full user who has the rights from another role needs no second one; and nobody gives a role to themselves.
        if (signIn.rights(members.of(worker), app.key()).equals(app.permissions())) return;
        members.giveApp(tenant, by, worker, new WorkerMemberships.AppRole(app.key(), app.name(), app.moduleKey(), app.permissions()), unitIds, until, "Field worker with the app " + app.name());
    }

    private String name(TenantId tenant, UUID worker) {
        return jdbc.queryForList("SELECT trim(u.first_name || ' ' || u.last_name) FROM workers w JOIN users u ON u.id = w.membership_id WHERE w.membership_id = ? AND w.tenant_id = ?", String.class, worker, tenant.getValue()).stream().findFirst()
                .orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Worker not found"));
    }

    private WorkerApp app(String key) { return apps.find(key).orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "App not found")); }

    static String reason(String why) {
        if (blank(why)) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "REASON_REQUIRED", "Say why, in a few words. It is kept in the history.");
        String s = why.trim();
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static Instant at(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static HandyFlowException refuse(HttpStatus status, String code, String message) { return WorkerSignIn.refuse(status, code, message); }
}
