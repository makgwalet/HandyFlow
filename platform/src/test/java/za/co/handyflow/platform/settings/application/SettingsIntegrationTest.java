package za.co.handyflow.platform.settings.application;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.TwoCompanies;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.settings.application.SettingsService.Change;
import za.co.handyflow.platform.settings.application.SettingsService.Past;
import za.co.handyflow.platform.settings.application.SettingsService.Problem;
import za.co.handyflow.platform.settings.application.SettingsService.Refused;
import za.co.handyflow.platform.settings.application.SettingsService.Save;
import za.co.handyflow.platform.settings.application.SettingsService.Value;
import za.co.handyflow.platform.settings.application.SettingsService.Who;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ScopeFilter;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Type;
import za.co.handyflow.platform.shared.SettingOverrides;
import za.co.handyflow.platform.shared.SettingsContributor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/** Settings from the declaration to a branch's own value, with a clinic module that is made for the test. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class SettingsIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    /** A module whose own table is a map. */
    static class Sample implements SettingsContributor {
        static final Map<UUID, Map<String, Object>> TABLE = new ConcurrentHashMap<>();
        static final Set<String> READ = Set.of("CLINIC_READ");
        @Override public String module() { return "clinic"; }
        @Override public String title() { return "Sample clinic"; }
        @Override public List<Group> groups() {
            return List.of(new Group("sample.limits", "", "Limits", null, List.of(
                            SettingDefinition.of("sample.limits.low", Type.DECIMAL, "Low", null, new BigDecimal("1"), READ, "CLINIC_ADMIN").must().between(0, 1000).perBranch(),
                            SettingDefinition.of("sample.limits.high", Type.DECIMAL, "High", null, null, READ, "CLINIC_ADMIN").between(0, 1000).perBranch())),
                    new Group("sample.other", "", "Other", null, List.of(
                            SettingDefinition.of("sample.other.name", Type.TEXT, "Name", null, null, READ, "CLINIC_ADMIN"),
                            SettingDefinition.of("sample.other.account", Type.TEXT, "Account", null, null, READ, "CLINIC_ADMIN").hidden(),
                            SettingDefinition.of("sample.other.why", Type.YES_NO, "Needs a reason", null, false, READ, "CLINIC_ADMIN").withReason())));
        }
        @Override public Map<String, Object> read(TenantId t) {
            Map<String, Object> out = new HashMap<>(Map.of("sample.limits.low", new BigDecimal("1"), "sample.other.why", false));
            out.putAll(TABLE.getOrDefault(t.getValue(), Map.of()));
            return out;
        }
        @Override public Map<String, String> check(String group, Map<String, Object> v) {
            return v.get("sample.limits.high") instanceof BigDecimal h && h.compareTo((BigDecimal) v.get("sample.limits.low")) < 0 ? Map.of("sample.limits.high", "High must not be below low.") : Map.of();
        }
        @Override public void write(Write w) {
            if ("refuse".equals(w.values().get("sample.other.name"))) throw new IllegalArgumentException("The clinic refuses this name.");
            Map<String, Object> all = new HashMap<>(TABLE.getOrDefault(w.tenant().getValue(), Map.of()));
            all.putAll(w.values());
            TABLE.put(w.tenant().getValue(), all);
        }
    }

    @TestConfiguration static class Config { @Bean Sample sampleSettings() { return new Sample(); } }

    static final String LOW = "sample.limits.low", HIGH = "sample.limits.high", NAME = "sample.other.name", ACCOUNT = "sample.other.account", WHY = "sample.other.why", NOTES = "invoicing.notes.invoice";

    @Autowired JdbcTemplate jdbc;
    @Autowired Registration registration;
    @Autowired LegalDocuments legal;
    @Autowired SettingsService settings;
    @Autowired SettingsRegistry registry;
    @Autowired SettingOverrides overrides;
    @Autowired BookedSettings job;
    @Autowired za.co.handyflow.platform.invoicing.application.internal.DocumentDefaultsService documents;

    TenantId z;
    Who owner;
    UUID entity, durban, depot, branch;

    @BeforeEach void aCompany() {
        var zeta = TwoCompanies.company(registration, legal);
        z = TenantId.of(zeta.tenantId());
        owner = who(zeta.userId());
        jdbc.update("INSERT INTO subscriptions (tenant_id, plan_id, status, current_period_end) SELECT ?, (SELECT id FROM plans LIMIT 1), 'ACTIVE', now() + interval '30 days' WHERE NOT EXISTS (SELECT 1 FROM subscriptions WHERE tenant_id = ?)", z.getValue(), z.getValue());
        clinic("ACTIVE");
        UUID group = UUID.randomUUID();
        jdbc.update("INSERT INTO organisations (id, tenant_id, name) VALUES (?, ?, 'Zeta group')", group, z.getValue());
        entity = UUID.randomUUID();
        jdbc.update("INSERT INTO legal_entities (id, tenant_id, organisation_id, legal_name) VALUES (?, ?, ?, 'Zeta KZN (Pty) Ltd')", entity, z.getValue(), group);
        // A branch of Invoicing, which the tree of branches takes over by itself, with a site under it.
        branch = UUID.randomUUID();
        jdbc.update("INSERT INTO inv_branch (id, tenant_id, code, name) VALUES (?, ?, 'DBN', 'Durban')", branch, z.getValue());
        durban = jdbc.queryForObject("SELECT org_unit_id FROM org_unit_sources WHERE tenant_id = ? AND source = 'INVOICE_BRANCH' AND source_id = ?", UUID.class, z.getValue(), branch);
        jdbc.update("UPDATE org_units SET entity_id = ? WHERE id = ?", entity, durban);
        depot = unit("Durban depot", durban);
    }

    @AfterEach void leave() { TwoCompanies.nobody(); Sample.TABLE.clear(); }

    private UUID unit(String name, UUID parent) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO org_units (id, tenant_id, parent_id, type, name) VALUES (?, ?, ?, 'SITE', ?)", id, z.getValue(), parent, name);
        return id;
    }
    private void clinic(String status) {
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status) VALUES (?, 'clinic', ?) ON CONFLICT (tenant_id, module_key) DO UPDATE SET status = EXCLUDED.status, access_until = NULL, cancelled_at = CASE WHEN EXCLUDED.status = 'CANCELLED' THEN now() - interval '1 day' END",
                z.getValue(), status);
        EntitlementChanges.of(z.getValue());
    }
    private Who who(UUID person) {
        return new Who(z, person, Set.copyOf(jdbc.queryForList("SELECT DISTINCT p.name FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = ?", String.class, person)));
    }
    private Who person(String role, String... rights) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, status, email_verified) VALUES (?, ?, ?, 'x', 'Sipho', 'Dlamini', 'ACTIVE', TRUE)", id, z.getValue(), id + "@example.com");
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", id, TwoCompanies.role(jdbc, z.getValue(), role, rights));
        return who(id);
    }
    private static String at(UUID unit) { return "UNIT:" + unit; }
    private Value get(Who w, String scope, String key) { return settings.values(w, scope).values().stream().filter(v -> v.key().equals(key)).findFirst().orElse(null); }
    private Change set(String scope, String key, Object value) { return new Change(key, value, null, null, get(owner, scope, key).version()); }
    private Change reset(String scope, String key) { return new Change(key, null, true, null, get(owner, scope, key).version()); }
    private void save(String scope, Change... changes) { settings.save(owner, scope, new Save(Arrays.asList(changes), null, null)); }
    private List<Past> history(String scope, String key) { return settings.history(owner, key, scope); }
    private static Refused refused(String code, org.junit.jupiter.api.function.Executable what) { Refused e = assertThrows(Refused.class, what); assertEquals(code, e.code); return e; }
    private static void missing(org.junit.jupiter.api.function.Executable what) { assertEquals(404, assertThrows(HandyFlowException.class, what).getStatus().value()); }
    private boolean listed(Who w, String key) { return settings.definitions(w).sections().stream().flatMap(s -> s.cards().stream()).flatMap(c -> c.settings().stream()).anyMatch(s -> s.key().equals(key)); }

    private void has(String scope, String key, Object value, String from) {
        Value v = get(owner, scope, key);
        assertEquals(value, v.value());
        assertEquals(from, v.from().place());
    }

    @Test @DisplayName("Standard value, company, legal entity, branch, site: the nearest one wins, on the screen and for the module that asks")
    void inheritance() {
        has(at(depot), LOW, "1", "STANDARD");
        save("COMPANY", set("COMPANY", LOW, "10"));
        has("COMPANY", LOW, "10", "COMPANY"); has(at(depot), LOW, "10", "COMPANY");
        assertTrue(overrides.of(z, ScopeFilter.Source.INVOICE_BRANCH, branch, LOW).isEmpty());   // the module's own value counts
        save("ENTITY:" + entity, set("ENTITY:" + entity, LOW, "20"));
        has(at(durban), LOW, "20", "ENTITY"); has(at(depot), LOW, "20", "ENTITY"); has("COMPANY", LOW, "10", "COMPANY");
        save(at(durban), set(at(durban), LOW, "30"));
        Value below = get(owner, at(depot), LOW), here = get(owner, at(durban), LOW);
        assertEquals("30", below.value()); assertEquals("UNIT", below.from().place()); assertEquals("Durban", below.from().name()); assertFalse(below.own());
        assertTrue(here.own()); assertEquals("20", here.without()); assertEquals("Zeta KZN (Pty) Ltd", here.withoutFrom().name());
        assertEquals(new BigDecimal("30"), overrides.of(z, ScopeFilter.Source.INVOICE_BRANCH, branch, LOW).get(LOW));
        // A branch elsewhere has nothing of this, and only what a branch can have is listed for one.
        has(at(unit("Pretoria", null)), LOW, "10", "COMPANY");
        assertNull(get(owner, at(durban), NAME));
        assertNull(get(owner, at(durban), "company.name"));
    }

    @Test @DisplayName("A branch goes back to what is above it, also after the company changed, and empty is a value of its own")
    void branchReset() {
        save("COMPANY", set("COMPANY", HIGH, "100"));
        save(at(durban), set(at(durban), HIGH, null));
        Value none = get(owner, at(durban), HIGH);
        assertNull(none.value()); assertTrue(none.own()); assertEquals("100", none.without());
        var asked = overrides.of(z, ScopeFilter.Source.INVOICE_BRANCH, branch, HIGH);
        assertTrue(asked.containsKey(HIGH)); assertNull(asked.get(HIGH));
        save("COMPANY", set("COMPANY", HIGH, "200"));
        save(at(durban), reset(at(durban), HIGH));
        has(at(durban), HIGH, "200", "COMPANY");
        assertFalse(get(owner, at(durban), HIGH).own());
        assertEquals(List.of("RESET", "SET"), history(at(durban), HIGH).stream().map(Past::kind).toList());
        // Resetting once more is nothing, and no line.
        save(at(durban), reset(at(durban), HIGH));
        assertEquals(2, history(at(durban), HIGH).size());
        // Back to the standard value of HandyFlow.
        save("COMPANY", reset("COMPANY", HIGH));
        has("COMPANY", HIGH, null, "STANDARD");
    }

    @Test @DisplayName("Seen with a right to read, changed only with the right to change, and not there without either")
    void permissions() {
        Who reader = person("READER", "CLINIC_READ"), stranger = person("STRANGER", "FLEET_READ");
        assertTrue(listed(owner, LOW)); assertTrue(listed(reader, LOW)); assertFalse(listed(stranger, LOW));
        assertFalse(get(reader, "COMPANY", LOW).mayChange());
        assertEquals("PERMISSION_DENIED", assertThrows(HandyFlowException.class, () -> settings.save(reader, "COMPANY", new Save(List.of(set("COMPANY", LOW, "5")), null, null))).getErrorCode());
        assertNull(get(stranger, "COMPANY", LOW));
        missing(() -> settings.save(stranger, "COMPANY", new Save(List.of(set("COMPANY", LOW, "5")), null, null)));
        missing(() -> settings.history(stranger, LOW, "COMPANY"));
        missing(() -> settings.values(stranger, at(durban)));
        assertEquals(403, assertThrows(HandyFlowException.class, () -> settings.history(reader, LOW, "COMPANY")).getStatus().value());
        assertTrue(settings.definitions(stranger).units().isEmpty());
        has("COMPANY", LOW, "1", "STANDARD");
    }

    @Test @DisplayName("Every right that a setting or tool names exists in the catalogue")
    void rightsExist() {
        Set<String> known = Set.copyOf(jdbc.queryForList("SELECT name FROM permissions", String.class));
        for (var e : registry.all()) {
            assertTrue(known.containsAll(e.setting().read()), e.setting().key() + " read " + e.setting().read());
            assertTrue(known.containsAll(e.setting().write()), e.setting().key() + " write " + e.setting().write());
        }
        for (var c : registry.contributors()) for (var p : c.panels()) assertTrue(known.containsAll(p.rights()), p.key() + " " + p.rights());
    }

    @Test @DisplayName("The settings of an application the company does not have are not there; cancelled hides them, and they come back as they were, also a branch's own")
    void entitlement() {
        save("COMPANY", set("COMPANY", LOW, "10"));
        save(at(durban), set(at(durban), LOW, "30"));
        Change late = set("COMPANY", LOW, "11");
        clinic("CANCELLED");
        assertFalse(listed(owner, LOW));
        assertTrue(settings.definitions(owner).sections().stream().noneMatch(s -> "clinic".equals(s.module())));
        assertNull(get(owner, "COMPANY", LOW));
        missing(() -> settings.save(owner, "COMPANY", new Save(List.of(late), null, null)));
        missing(() -> settings.history(owner, LOW, "COMPANY"));
        assertTrue(listed(owner, "company.name"));
        clinic("ACTIVE");
        has("COMPANY", LOW, "10", "COMPANY"); has(at(durban), LOW, "30", "UNIT");
        assertEquals(1, history(at(durban), LOW).size());
        jdbc.update("DELETE FROM tenant_modules WHERE tenant_id = ? AND module_key = 'clinic'", z.getValue()); EntitlementChanges.of(z.getValue());
        assertFalse(listed(owner, LOW));
    }

    @Test @DisplayName("Two people change the same setting: the second is told and sees what it is now, and nothing of theirs is saved")
    void conflict() {
        Change mine = set("COMPANY", LOW, "7"), mineToo = set("COMPANY", NAME, "Mine");
        save("COMPANY", set("COMPANY", LOW, "8"));
        Refused e = refused("VERSION_CONFLICT", () -> save("COMPANY", mine, mineToo));
        assertEquals(409, e.status.value());
        @SuppressWarnings("unchecked") List<Value> now = (List<Value>) e.data;
        assertEquals(1, now.size()); assertEquals("8", now.get(0).value());
        assertNull(get(owner, "COMPANY", NAME).value());
        save("COMPANY", new Change(LOW, "7", null, null, now.get(0).version()), mineToo);
        has("COMPANY", LOW, "7", "COMPANY");
        // Also when it was changed in the module's own screen, where no version is kept.
        Change old = set("COMPANY", LOW, "9");
        Sample.TABLE.get(z.getValue()).put(LOW, new BigDecimal("12"));
        refused("VERSION_CONFLICT", () -> save("COMPANY", old));
        // A change of the company is no clash for a branch.
        Change ofBranch = set(at(durban), LOW, "30");
        save("COMPANY", set("COMPANY", LOW, "13"));
        save(at(durban), ofBranch);
        refused("VERSION_CONFLICT", () -> save(at(durban), ofBranch));
    }

    @Test @DisplayName("Two saves at the same moment: one of them wins and the other is told")
    void atOnce() throws Exception {
        Change a = set("COMPANY", LOW, "5"), b = set("COMPANY", LOW, "6");
        List<String> ends = new java.util.concurrent.CopyOnWriteArrayList<>();
        Thread[] two = new Thread[2];
        Change[] what = {a, b};
        for (int i = 0; i < 2; i++) { Change c = what[i]; two[i] = new Thread(() -> { try { save("COMPANY", c); ends.add("SAVED"); } catch (Refused e) { ends.add(e.code); } }); }
        for (Thread t : two) t.start();
        for (Thread t : two) t.join();
        assertEquals(Set.of("SAVED", "VERSION_CONFLICT"), Set.copyOf(ends));
    }

    @Test @DisplayName("History: before, after, who and why; the value from before the first change can be restored, and so can one changed elsewhere")
    void history() {
        Sample.TABLE.put(z.getValue(), new HashMap<>(Map.of(NAME, "From the old days")));
        settings.save(owner, "COMPANY", new Save(List.of(set("COMPANY", NAME, "New")), "We have a new name", null));
        List<Past> h = history("COMPANY", NAME);
        assertEquals(2, h.size());
        assertEquals("New", h.get(0).after()); assertEquals("From the old days", h.get(0).before()); assertEquals("We have a new name", h.get(0).reason()); assertNotNull(h.get(0).by()); assertTrue(h.get(0).now()); assertFalse(h.get(0).mayRestore());
        assertEquals("FOUND", h.get(1).kind()); assertNull(h.get(1).by()); assertTrue(h.get(1).mayRestore());
        save("COMPANY", new Change(NAME, null, null, h.get(1).version(), get(owner, "COMPANY", NAME).version()));
        has("COMPANY", NAME, "From the old days", "COMPANY");
        assertEquals(3, history("COMPANY", NAME).size());   // restoring adds, it does not go back
        // The old screen of the module writes past us. It shows, and is kept with the next change.
        Sample.TABLE.get(z.getValue()).put(NAME, "Elsewhere");
        Past seen = history("COMPANY", NAME).get(0);
        assertEquals("Elsewhere", seen.after()); assertTrue(seen.now()); assertEquals("FOUND", seen.kind());
        save("COMPANY", set("COMPANY", NAME, "Last"));
        assertEquals(List.of("Last", "Elsewhere", "From the old days", "New", "From the old days"), history("COMPANY", NAME).stream().map(Past::after).toList());
        assertThrows(RuntimeException.class, () -> jdbc.update("UPDATE setting_versions SET value = '1' WHERE tenant_id = ?", z.getValue()));
    }

    @Test @DisplayName("A sensitive value never comes out whole and is not readable in the table, and can still be restored")
    void sensitive() {
        save("COMPANY", set("COMPANY", ACCOUNT, "1234567890"));
        save("COMPANY", set("COMPANY", ACCOUNT, "9876543210"));
        assertEquals("•••• 3210", get(owner, "COMPANY", ACCOUNT).value());
        List<Past> h = history("COMPANY", ACCOUNT);
        assertEquals("•••• 7890", h.get(1).after()); assertEquals("•••• 7890", h.get(0).before());
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM setting_versions WHERE tenant_id = ? AND (value::text LIKE '%7890%' OR value_before::text LIKE '%7890%')", Integer.class, z.getValue()));
        save("COMPANY", new Change(ACCOUNT, null, null, h.get(1).version(), get(owner, "COMPANY", ACCOUNT).version()));
        assertEquals("1234567890", Sample.TABLE.get(z.getValue()).get(ACCOUNT));
    }

    @Test @DisplayName("All that is wrong is said at once, a rule across fields too, and then nothing is saved")
    void validation() {
        Refused e = refused("VALIDATION_FAILED", () -> save("COMPANY", set("COMPANY", LOW, "5000"), set("COMPANY", NAME, "x".repeat(300)), set("COMPANY", WHY, true)));
        assertEquals(422, e.status.value());
        @SuppressWarnings("unchecked") List<Problem> all = (List<Problem>) e.data;
        assertEquals(List.of(LOW, NAME, WHY), all.stream().map(Problem::field).toList());
        assertEquals("REASON_REQUIRED", all.get(2).code());
        save(at(durban), set(at(durban), LOW, "50"));
        assertEquals("High must not be below low.", refused("VALIDATION_FAILED", () -> save(at(durban), set(at(durban), HIGH, "40"))).getMessage());
        assertEquals("The clinic refuses this name.", refused("VALIDATION_FAILED", () -> save("COMPANY", set("COMPANY", LOW, "2"), set("COMPANY", NAME, "refuse"))).getMessage());
        assertTrue(history("COMPANY", LOW).isEmpty());
        missing(() -> settings.save(owner, "COMPANY", new Save(List.of(new Change("no.such", "1", null, null, "0")), null, null)));
        missing(() -> settings.save(owner, at(durban), new Save(List.of(new Change(NAME, "1", null, null, "0")), null, null)));
    }

    @Test @DisplayName("From a day on: a branch's value counts by itself, a company's is written by the job, and one that has not started can be cancelled")
    void booked() {
        LocalDate day = BusinessTime.sastToday().plusDays(5);
        settings.save(owner, "COMPANY", new Save(List.of(set("COMPANY", LOW, "15"), set("COMPANY", HIGH, "90")), null, day));
        settings.save(owner, at(durban), new Save(List.of(set(at(durban), LOW, "35")), null, day));
        has("COMPANY", LOW, "1", "STANDARD"); has(at(durban), LOW, "1", "STANDARD");
        assertEquals("15", get(owner, "COMPANY", LOW).booked().get(0).value());
        job.start();
        has("COMPANY", LOW, "1", "STANDARD");
        // A change now does not take the booked one away.
        save("COMPANY", set("COMPANY", LOW, "3"));
        // The table does not let a day be changed, so the test makes the day come with lines that are the same but for the day.
        jdbc.update("""
                INSERT INTO setting_versions (tenant_id, setting_key, entity_id, unit_id, version, kind, state, shape, value, value_before, secret, starts_at, change_id, changed_by)
                SELECT tenant_id, setting_key, entity_id, unit_id, version + 100, kind, state, shape, value, value_before, secret, now(), change_id, changed_by FROM setting_versions WHERE tenant_id = ? AND state = 'BOOKED'""", z.getValue());
        jdbc.update("UPDATE setting_versions SET state = 'CANCELLED' WHERE tenant_id = ? AND state = 'BOOKED' AND version < 100", z.getValue());
        has(at(durban), LOW, "35", "UNIT"); has("COMPANY", LOW, "3", "COMPANY");
        job.start();
        has("COMPANY", LOW, "15", "COMPANY"); has("COMPANY", HIGH, "90", "COMPANY"); has(at(durban), LOW, "35", "UNIT");
        assertTrue(get(owner, "COMPANY", LOW).booked().isEmpty());
        settings.save(owner, "COMPANY", new Save(List.of(set("COMPANY", LOW, "16")), null, day));
        UUID id = get(owner, "COMPANY", LOW).booked().get(0).id();
        missing(() -> settings.cancel(person("OTHER", "FLEET_READ"), id));
        settings.cancel(owner, id);
        assertTrue(get(owner, "COMPANY", LOW).booked().isEmpty());
        assertEquals("CANCELLED", history("COMPANY", LOW).get(0).state());
        assertEquals("ALREADY_DONE", assertThrows(HandyFlowException.class, () -> settings.cancel(owner, id)).getErrorCode());
        refused("VALIDATION_FAILED", () -> settings.save(owner, "COMPANY", new Save(List.of(set("COMPANY", LOW, "17")), null, BusinessTime.sastToday().minusDays(1))));
    }

    @Test @DisplayName("A role for one branch changes that branch only; other branches and the branches of other companies are not found")
    void places() {
        Who local = person("LOCAL", "CLINIC_ADMIN");
        UUID line = jdbc.queryForObject("SELECT id FROM role_assignments WHERE membership_id = ?", UUID.class, local.person()), pretoria = unit("Pretoria", null);
        jdbc.update("UPDATE role_assignments SET scope = 'UNITS' WHERE id = ?", line);
        jdbc.update("INSERT INTO assignment_scopes (tenant_id, assignment_id, org_unit_id) VALUES (?, ?, ?)", z.getValue(), line, durban);
        assertEquals(Set.of(durban, depot), Set.copyOf(settings.definitions(local).units().stream().map(SettingPlaces.Unit::id).toList()));
        settings.save(local, at(depot), new Save(List.of(set(at(depot), LOW, "4")), null, null));
        has(at(depot), LOW, "4", "UNIT");
        missing(() -> settings.values(local, at(pretoria)));
        missing(() -> settings.values(local, "ENTITY:" + entity));
        assertFalse(get(local, "COMPANY", LOW).mayChange());
        assertEquals(403, assertThrows(HandyFlowException.class, () -> settings.save(local, "COMPANY", new Save(List.of(set("COMPANY", LOW, "5")), null, null))).getStatus().value());
        var other = TwoCompanies.company(registration, legal);
        UUID theirs = UUID.randomUUID();
        jdbc.update("INSERT INTO org_units (id, tenant_id, type, name) VALUES (?, ?, 'BRANCH', 'Theirs')", theirs, other.tenantId());
        missing(() -> settings.values(owner, at(theirs)));
        missing(() -> settings.values(owner, "UNIT:nonsense"));
    }

    @Test @DisplayName("Company and Invoicing are the tables they always were: a save goes there, and a branch starts its documents with its own notes")
    void realModules() {
        save("COMPANY", set("COMPANY", NOTES, "Pay by EFT."), set("COMPANY", "invoicing.reminders.days", List.of(2, 9)), set("COMPANY", "invoicing.approval.limit", "50000"));
        assertEquals("Pay by EFT.", jdbc.queryForObject("SELECT invoice_notes FROM inv_document_defaults WHERE tenant_id = ?", String.class, z.getValue()));
        assertEquals("2,9", jdbc.queryForObject("SELECT ladder FROM inv_reminder_settings WHERE tenant_id = ?", String.class, z.getValue()));
        assertEquals(0, new BigDecimal("50000").compareTo(jdbc.queryForObject("SELECT invoice_threshold FROM inv_approval_settings WHERE tenant_id = ?", BigDecimal.class, z.getValue())));
        refused("VALIDATION_FAILED", () -> save("COMPANY", set("COMPANY", "invoicing.reminders.days", List.of(9, 2))));
        save(at(durban), set(at(durban), NOTES, "Durban bank details below."));
        assertEquals("Durban bank details below.", overrides.of(z, ScopeFilter.Source.INVOICE_BRANCH, branch, NOTES).get(NOTES));
        assertEquals("Durban bank details below.", documents.get(z, branch).invoiceNotes());
        assertEquals("Pay by EFT.", documents.get(z, null).invoiceNotes());
        save("COMPANY", set("COMPANY", "company.vat_number", "4123456789"), set("COMPANY", "company.address.city", "Durban"));
        save("COMPANY", set("COMPANY", "company.vat_number", null));
        assertNull(jdbc.queryForObject("SELECT vat_number FROM tenants WHERE id = ?", String.class, z.getValue()));
        assertEquals("Durban", jdbc.queryForObject("SELECT address ->> 'city' FROM tenants WHERE id = ?", String.class, z.getValue()));
        refused("VALIDATION_FAILED", () -> save("COMPANY", set("COMPANY", "company.name", " ")));
        settings.save(owner, "COMPANY", new Save(List.of(set("COMPANY", "security.sign_in.attempts", 4)), "Too many guesses", null));
        assertEquals(4, jdbc.queryForObject("SELECT max_attempts FROM login_lockout_settings WHERE tenant_id = ?", Integer.class, z.getValue()));
        settings.save(owner, "COMPANY", new Save(List.of(reset("COMPANY", "security.sign_in.attempts"), reset("COMPANY", "security.sign_in.minutes")), "Back to normal", null));
        has("COMPANY", "security.sign_in.attempts", 5, "STANDARD");
    }
}
