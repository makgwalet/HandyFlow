package za.co.handyflow.platform.privacy.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.privacy.application.TenantTables.Table;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * How long each kind of record is kept. A dry run counts what would go and changes nothing; it runs by itself each month. Something is removed only when an adviser has
 * confirmed the period, the rule is switched on, one person asked for a run after seeing the dry run, and another person approved it. The result of a run is its certificate.
 * <p>
 * Two scopes. PLATFORM: technical records of everybody. CLOSED: the records of a company that has closed, counted from the day it closed. The records of a company that is
 * open are never touched here; its own modules have settings for that.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Retention {

    public record Rule(String key, String scope, String title, int months, String basis, String confirmedBy, String mode, String updatedBy, Instant updatedAt) {}

    /** @param company the closed company, or null for a platform rule
     *  @param rows    how many would go, or went
     *  @param kept    how many stay although their time is over, and why */
    public record Item(String rule, String title, String mode, UUID company, String companyName, String what, long rows, String kept) {}

    public record Run(UUID id, String state, String askedBy, Instant askedAt, String decidedBy, Instant decidedAt, Instant finishedAt, List<Item> items, String problem) {}

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Set<String> TAX = Set.of("accounting", "invoicing", "billing", "ap", "expenses", "pos", "payments", "paymentevents", "bookkeeping", "accountant"),
            LABOUR = Set.of("hr", "payrollbureau", "workers"), HEALTH = Set.of("clinic");
    /** What stays of a closed company: that it existed, that it closed, what it agreed to and who looked at it. */
    static final Set<String> STAYS = Set.of("tenants", "company_closures", "legal_acceptances", "admin_impersonation_sessions", "support_session_views", "support_data_permissions", "privacy_breach_companies", "subscriptions", "subscription_events",
            "access_audit_events", "users", "accounts");

    private final JdbcTemplate jdbc;
    private final TenantTables tables;
    private final FileStorageService store;
    private final PlatformStaffFacade staff;
    private final PlatformTransactionManager transactions;

    @Autowired(required = false)
    private SchedulerLease lease;

    // ── The schedule ────────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Rule> rules() {
        return jdbc.query("SELECT rule_key, scope, title, months, basis, confirmed_by, mode, updated_by, updated_at FROM retention_rules ORDER BY sort_order",
                (rs, i) -> new Rule(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getTimestamp(9).toInstant()));
    }

    /** Another period needs a new confirmation: the old one was for the old number. */
    @Transactional
    public Rule change(UUID by, String email, String key, int months, String confirmedBy, boolean on) {
        Rule r = rules().stream().filter(x -> x.key().equals(key)).findFirst().orElseThrow(() -> People.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Rule not found"));
        if (months < 1 || months > 600) throw People.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Choose 1 to 600 months.");
        String who = confirmedBy == null || confirmedBy.isBlank() ? null : confirmedBy.strip();
        if (who != null && who.length() > 200) throw People.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "The adviser's name is too long.");
        if (on && who == null) throw People.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "ADVISER_NEEDED", "Write down which adviser confirmed this period before the rule may remove anything.");
        if (on && months != r.months() && who.equals(r.confirmedBy())) throw People.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "ADVISER_NEEDED", "The period is new. Write down who confirmed the new one, and when.");
        jdbc.update("UPDATE retention_rules SET months = ?, confirmed_by = ?, mode = ?, updated_by = ?, updated_at = now() WHERE rule_key = ?", months, who, on ? "ON" : "DRY_RUN", email, key);
        staff.audit(by, email, "RETENTION_RULE_CHANGED", "RETENTION_RULE", key, r.title(), Map.of("months", months, "was", r.months(), "mode", on ? "ON" : "DRY_RUN", "confirmedBy", who == null ? "" : who));
        return rules().stream().filter(x -> x.key().equals(key)).findFirst().orElseThrow();
    }

    // ── Runs ────────────────────────────────────────────────────────────────────────────────────────────────────────

    /** Counts, and changes nothing but the list of runs. */
    @Transactional
    public Run dryRun(UUID by, String email) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO retention_runs (id, state, asked_by, asked_email, finished_at, result) VALUES (?, 'DRY_RUN', ?, ?, now(), CAST(? AS jsonb))", id, by, email, PrivacyLog.json(look(false)));
        return one(id);
    }

    /** Asks for a real run of the rules that are on. It holds the counts of this moment, for the second person to read. */
    @Transactional
    public Run ask(UUID by, String email) {
        List<Item> due = look(true);
        if (due.stream().allMatch(i -> i.rows() == 0)) throw People.refuse(HttpStatus.CONFLICT, "NOTHING_DUE", "Nothing is due under the rules that are switched on.");
        UUID id = UUID.randomUUID();
        try { jdbc.update("INSERT INTO retention_runs (id, state, asked_by, asked_email, result) VALUES (?, 'ASKED', ?, ?, CAST(? AS jsonb))", id, by, email, PrivacyLog.json(due)); }
        catch (DuplicateKeyException e) { throw People.refuse(HttpStatus.CONFLICT, "RUN_OPEN", "A run is waiting or going on already."); }
        staff.audit(by, email, "RETENTION_RUN_ASKED", "RETENTION_RUN", id.toString(), null, Map.of("rows", due.stream().mapToLong(Item::rows).sum()));
        staff.tell("RETENTION", "A removal of old records waits for a second person", email + " asked for it. Read the counts before you agree: it cannot be undone.", null);
        return one(id);
    }

    /** The approval starts the work; the job does it within a minute. */
    @Transactional
    public Run decide(UUID by, String email, UUID id, boolean yes) {
        Map<String, Object> r = jdbc.queryForList("SELECT state, asked_by FROM retention_runs WHERE id = ? FOR UPDATE", id).stream().findFirst().orElseThrow(() -> People.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Run not found"));
        if (!"ASKED".equals(r.get("state"))) throw People.refuse(HttpStatus.CONFLICT, "NOT_WAITING", "This run is not waiting for a decision.");
        if (yes && by.equals(r.get("asked_by"))) throw People.refuse(HttpStatus.FORBIDDEN, "SECOND_PERSON", "Someone else must approve what you asked for.");
        jdbc.update("UPDATE retention_runs SET state = ?, decided_by = ?, decided_email = ?, decided_at = now() WHERE id = ?", yes ? "RUNNING" : "REFUSED", by, email, id);
        staff.audit(by, email, yes ? "RETENTION_RUN_APPROVED" : "RETENTION_RUN_REFUSED", "RETENTION_RUN", id.toString(), null, null);
        return one(id);
    }

    @Transactional(readOnly = true)
    public List<Run> runs() { return jdbc.query("SELECT * FROM retention_runs ORDER BY asked_at DESC LIMIT 50", (rs, i) -> run(rs)); }

    private Run one(UUID id) { return jdbc.query("SELECT * FROM retention_runs WHERE id = ?", (rs, i) -> run(rs), id).get(0); }

    private static Run run(java.sql.ResultSet rs) throws SQLException {
        try {
            return new Run(rs.getObject("id", UUID.class), rs.getString("state"), rs.getString("asked_email"), CompanyExports.at(rs.getTimestamp("asked_at")), rs.getString("decided_email"), CompanyExports.at(rs.getTimestamp("decided_at")),
                    CompanyExports.at(rs.getTimestamp("finished_at")), JSON.readValue(rs.getString("result"), new TypeReference<List<Item>>() {}), rs.getString("problem"));
        } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    /** The first of each month at 03:10: a dry run, so that somebody looks before anything piles up. */
    @Scheduled(cron = "0 10 3 1 * *", zone = "Africa/Johannesburg")
    public void monthly() { SchedulerLease.runInTransaction(lease, "privacy.Retention.monthly", Duration.ofHours(1), () -> dryRun(null, "monthly dry run")); }

    @Scheduled(fixedDelay = 60_000, initialDelay = 90_000)
    public void work() { SchedulerLease.run(lease, "privacy.Retention.work", Duration.ofHours(2), this::workNow); }

    void workNow() {
        for (UUID id : jdbc.queryForList("SELECT id FROM retention_runs WHERE state = 'RUNNING'", UUID.class)) {
            try {
                List<Item> done = remove();
                jdbc.update("UPDATE retention_runs SET state = 'DONE', finished_at = now(), result = CAST(? AS jsonb) WHERE id = ?", PrivacyLog.json(done), id);
                staff.tell("RETENTION", "Old records were removed", done.stream().mapToLong(Item::rows).sum() + " records. The certificate is in the list of runs.", null);
            } catch (RuntimeException e) {
                log.error("[Retention] run {} failed", id, e);
                jdbc.update("UPDATE retention_runs SET state = 'FAILED', finished_at = now(), problem = ? WHERE id = ?", "It stopped: " + e.getClass().getSimpleName() + ". Everything that was finished stays finished; ask for a new run.", id);
            }
        }
    }

    // ── What is due ─────────────────────────────────────────────────────────────────────────────────────────────────

    /** @param count and change have the same condition, with one ? for the number of months */
    private record Technical(String what, String count, String change) {}

    private static final Map<String, Technical> TECHNICAL = Map.of(
            "SIGN_IN_SESSIONS", new Technical("Network address and browser of ended sign-in sessions", " FROM refresh_tokens WHERE COALESCE(revoked_at, expires_at) < now() - make_interval(months => ?) AND (ip_address IS NOT NULL OR user_agent IS NOT NULL OR device_fingerprint IS NOT NULL)", "UPDATE refresh_tokens SET ip_address = NULL, user_agent = NULL, device_fingerprint = NULL"),
            "LEGAL_ADDRESS", new Technical("Network address of an acceptance", " FROM legal_acceptances WHERE accepted_at < now() - make_interval(months => ?) AND ip_address IS NOT NULL", "UPDATE legal_acceptances SET ip_address = NULL"),
            "NOTIFICATIONS", new Technical("Notifications", " FROM notifications WHERE created_at < now() - make_interval(months => ?)", "DELETE FROM notifications"),
            "AI_LOG", new Technical("Lines of the AI call log", " FROM ai_call_log WHERE asked_at < now() - make_interval(months => ?)", "DELETE FROM ai_call_log"));

    static String group(String module) { return TAX.contains(module) ? "CLOSED_TAX" : LABOUR.contains(module) ? "CLOSED_LABOUR" : HEALTH.contains(module) ? "CLOSED_HEALTH" : "CLOSED_OTHER"; }

    private record Company(UUID id, String name, Instant closed) {}

    private List<Company> closedFor(int months) {
        return jdbc.query("SELECT c.tenant_id, t.name, c.closed_at FROM company_closures c JOIN tenants t ON t.id = c.tenant_id WHERE c.state = 'CLOSED' AND t.status = 'CANCELLED' AND c.closed_at < now() - make_interval(months => ?) ORDER BY c.closed_at",
                (rs, i) -> new Company(rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3).toInstant()), months);
    }

    private List<Item> look(boolean onlyOn) {
        List<Item> out = new ArrayList<>();
        List<Table> all = null;
        for (Rule r : rules()) {
            if (onlyOn && !"ON".equals(r.mode())) continue;
            Technical t = TECHNICAL.get(r.key());
            if (t != null) { out.add(new Item(r.key(), r.title(), r.mode(), null, null, t.what(), number("SELECT count(*)" + t.count(), r.months()), null)); continue; }
            for (Company c : closedFor(r.months())) {
                if (all == null) all = tables.all();
                for (Table x : mine(all, r.key())) {
                    long n = number("SELECT count(*) FROM " + TenantTables.quoted(x.name()) + " WHERE " + x.where(), c.id());
                    if (n > 0) out.add(new Item(r.key(), r.title(), r.mode(), c.id(), c.name(), x.name(), n, null));
                }
            }
        }
        return out;
    }

    private static List<Table> mine(List<Table> all, String rule) { return all.stream().filter(x -> x.where() != null && !STAYS.contains(x.name()) && group(x.module()).equals(rule)).toList(); }

    private long number(String sql, Object arg) { Long n = jdbc.queryForObject(sql, Long.class, arg); return n == null ? 0 : n; }

    // ── Removing ────────────────────────────────────────────────────────────────────────────────────────────────────

    private List<Item> remove() {
        List<Item> out = new ArrayList<>();
        List<Table> all = tables.all();
        Map<String, Set<String>> along = tables.takenAlong();
        List<Rule> on = rules().stream().filter(r -> "ON".equals(r.mode())).toList();
        TransactionTemplate own = new TransactionTemplate(transactions);
        own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        for (Rule r : on) {
            Technical t = TECHNICAL.get(r.key());
            if (t == null) continue;
            Integer n = own.execute(s -> jdbc.update(t.change() + t.count().substring(t.count().indexOf(" WHERE ")), r.months()));
            out.add(new Item(r.key(), r.title(), r.mode(), null, null, t.what(), n == null ? 0 : n, null));
        }
        // Per company, everything whose time is over together: the tables point to each other.
        Map<UUID, Company> companies = new HashMap<>();
        Map<UUID, Set<String>> due = new HashMap<>();
        for (Rule r : on) if (r.scope().equals("CLOSED")) for (Company c : closedFor(r.months())) { companies.put(c.id(), c); due.computeIfAbsent(c.id(), k -> new HashSet<>()).add(r.key()); }
        for (Company c : companies.values()) {
            List<String> files = new ArrayList<>();
            List<Item> items = own.execute(s -> company(c, due.get(c.id()), all, along, on, files));
            if (items != null) out.addAll(items);
            for (String key : files) try { store.delete(key); } catch (IOException e) { log.warn("[Retention] a file stays behind: {}", e.getMessage()); }
        }
        return out;
    }

    private List<Item> company(Company c, Set<String> rules, List<Table> all, Map<String, Set<String>> along, List<Rule> on, List<String> files) {
        List<Item> out = new ArrayList<>();
        Set<String> dueNames = all.stream().filter(t -> t.where() != null && !STAYS.contains(t.name()) && rules.contains(group(t.module()))).map(Table::name).collect(Collectors.toSet());
        Map<String, Rule> byKey = on.stream().collect(Collectors.toMap(Rule::key, r -> r));
        Map<Table, String> waiting = new HashMap<>();
        for (Table t : all) if (dueNames.contains(t.name())) waiting.put(t, "Other records still point to these");
        waiting.keySet().removeIf(t -> number(count(t), c.id()) == 0);
        Map<Table, String> stay = mustStay(c, all, Set.copyOf(waiting.keySet()), along);
        stay.forEach((t, why) -> { waiting.remove(t); out.add(item(byKey, t, c, 0, why)); });
        for (boolean more = true; more; ) {
            more = false;
            for (Table t : new LinkedHashSet<>(waiting.keySet())) {
                List<String> keys = keys(t, c.id());
                jdbc.execute("SAVEPOINT retention");
                try {
                    int n = jdbc.update("DELETE FROM " + TenantTables.quoted(t.name()) + " WHERE " + t.where(), c.id());
                    jdbc.execute("RELEASE SAVEPOINT retention");
                    if (n > 0) out.add(item(byKey, t, c, n, null));
                    files.addAll(keys);
                    waiting.remove(t);
                    more = true;
                } catch (DataAccessException e) {
                    jdbc.execute("ROLLBACK TO SAVEPOINT retention");
                    if (!"23503".equals(state(e))) waiting.put(t, "The table itself refuses: " + String.valueOf(e.getMostSpecificCause().getMessage()).split("\n")[0]);
                }
            }
        }
        waiting.forEach((t, why) -> { if (number(count(t), c.id()) > 0) out.add(item(byKey, t, c, 0, why)); });
        PrivacyLog.write(jdbc, c.id(), null, "HandyFlow", "RECORDS_REMOVED", "COMPANY", c.id(), c.name(), Map.of("rows", out.stream().mapToLong(Item::rows).sum()));
        return out;
    }

    /**
     * The due tables that something else still needs. Three kinds of need: deleting a row would take rows of a table along that must stay, or empty a value there; the table
     * itself refuses to lose rows; or a record that stays holds the id of one of these. Many ids in this database have no foreign key (an invoice and its customer), so the
     * database would not object to the last one. What stays has needs of its own, so this goes on until nothing new is found. It keeps whole tables of a company, never single rows.
     */
    private Map<Table, String> mustStay(Company c, List<Table> all, Set<Table> due, Map<String, Set<String>> along) {
        Map<Table, String> stay = new HashMap<>();
        Map<String, Table> byName = new HashMap<>();
        due.forEach(t -> byName.put(t.name(), t));
        jdbc.execute("CREATE TEMPORARY TABLE IF NOT EXISTS hf_due_ids (tbl text NOT NULL, id uuid NOT NULL) ON COMMIT DROP");
        jdbc.execute("TRUNCATE hf_due_ids");
        for (Table t : due) {
            if (t.columns().stream().anyMatch(x -> x.name().equals("id") && x.type().equals("uuid"))) jdbc.update("INSERT INTO hf_due_ids (tbl, id) SELECT ?, id FROM " + TenantTables.quoted(t.name()) + " WHERE " + t.where(), t.name(), c.id());
            String refusal = refusal(t, c.id());
            if (refusal != null) stay.put(t, refusal);
        }
        jdbc.execute("CREATE INDEX IF NOT EXISTS hf_due_ids_i ON hf_due_ids (id)");
        jdbc.execute("ANALYZE hf_due_ids");
        List<Table> look = new ArrayList<>(all.stream().filter(t -> t.where() != null && !due.contains(t) && number(count(t), c.id()) > 0).toList());
        look.addAll(stay.keySet());
        while (!look.isEmpty()) {
            Table k = look.remove(look.size() - 1);
            Set<String> needed = new HashSet<>();
            List<String> ids = k.columns().stream().filter(x -> x.type().equals("uuid") && !x.name().equals("id") && !x.name().equals("tenant_id")).map(x -> "SELECT " + TenantTables.quoted(x.name()) + " FROM " + TenantTables.quoted(k.name()) + " WHERE " + k.where()).toList();
            if (!ids.isEmpty()) needed.addAll(jdbc.queryForList("SELECT DISTINCT tbl FROM hf_due_ids WHERE id IN (" + String.join(" UNION ALL ", ids) + ")", String.class, java.util.Collections.nCopies(ids.size(), (Object) c.id()).toArray()));
            for (Table t : due) if (along.getOrDefault(t.name(), Set.of()).contains(k.name())) needed.add(t.name());
            for (String n : needed) {
                Table t = byName.get(n);
                if (t == null || t.equals(k) || stay.containsKey(t)) continue;
                stay.put(t, "Records that must stay point to these: " + k.name());
                look.add(t);
            }
        }
        return stay;
    }

    /** Tries it and takes it back. Null when the table lets go, or when only a foreign key holds it, which the order of the work solves. */
    private String refusal(Table t, UUID company) {
        jdbc.execute("SAVEPOINT retention_try");
        try { jdbc.update("DELETE FROM " + TenantTables.quoted(t.name()) + " WHERE " + t.where(), company); return null; }
        catch (DataAccessException e) { return "23503".equals(state(e)) ? null : "The table itself refuses: " + String.valueOf(e.getMostSpecificCause().getMessage()).split("\n")[0]; }
        finally { jdbc.execute("ROLLBACK TO SAVEPOINT retention_try"); jdbc.execute("RELEASE SAVEPOINT retention_try"); }
    }

    private static String state(DataAccessException e) { return e.getMostSpecificCause() instanceof SQLException x ? x.getSQLState() : ""; }

    private Item item(Map<String, Rule> rules, Table t, Company c, long rows, String kept) {
        Rule r = rules.get(group(t.module()));
        return new Item(r.key(), r.title(), r.mode(), c.id(), c.name(), t.name(), rows, kept == null ? null : number(count(t), c.id()) + " stay. " + (kept.length() > 300 ? kept.substring(0, 300) : kept));
    }

    private static String count(Table t) { return "SELECT count(*) FROM " + TenantTables.quoted(t.name()) + " WHERE " + t.where(); }

    private List<String> keys(Table t, UUID company) {
        List<String> out = new ArrayList<>();
        for (TenantTables.Column c : t.columns()) if (TenantTables.fileKey(c)) out.addAll(jdbc.queryForList("SELECT " + TenantTables.quoted(c.name()) + " FROM " + TenantTables.quoted(t.name()) + " WHERE " + t.where() + " AND " + TenantTables.quoted(c.name()) + " IS NOT NULL", String.class, company));
        return out;
    }
}
