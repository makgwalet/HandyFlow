package za.co.handyflow.platform.privacy.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.shared.AiGateway;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EncryptedStringConverter;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Export, closure, retention, breaches and AI on a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class DataRightsIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired CompanyExports exports;
    @Autowired TenantTables tables;
    @Autowired FileStorageService store;
    @Autowired Closures closures;
    @Autowired Retention retention;
    @Autowired Breaches breaches;
    @Autowired AiGateway ai;
    @Autowired AiControls controls;
    @MockitoBean EmailService email;

    private UUID tenant, other;
    private Me owner, second;

    @BeforeEach void twoCompanies() {
        jdbc.update("UPDATE company_exports SET state = 'FAILED' WHERE state IN ('WAITING', 'RUNNING')");
        tenant = company("Nkosi Transport");
        other = company("Elsewhere");
        owner = person(tenant, "Lerato", true);
        second = person(tenant, "Sipho", true);
    }

    // ── Export ──────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("The export takes every table, or says which one it leaves out and why")
    void everyTable() throws Exception {
        Map<String, byte[]> zip = export();
        JsonNode contents = new ObjectMapper().readTree(zip.get("contents.json")).get("tables");
        Set<String> listed = new TreeSet<>(), out = new TreeSet<>();
        contents.forEach(t -> { listed.add(t.get("table").asText()); if (!t.get("leftOut").isNull()) { out.add(t.get("table").asText()); assertFalse(t.get("leftOut").asText().isBlank()); } });
        Set<String> all = new TreeSet<>(jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE'", String.class));
        assertEquals(all, listed);
        assertTrue(all.size() > 1900);
        // Of the tables with a company in them only sign-in secrets, messages on their way and HandyFlow's own notes stay out.
        Set<String> withCompany = new TreeSet<>(jdbc.queryForList("SELECT c.table_name FROM information_schema.columns c JOIN information_schema.tables t ON t.table_name = c.table_name AND t.table_schema = c.table_schema AND t.table_type = 'BASE TABLE' WHERE c.table_schema = 'public' AND c.column_name = 'tenant_id'", String.class));
        withCompany.retainAll(out);
        assertTrue(withCompany.size() <= 20, "left out although they hold a company: " + withCompany);
        for (String t : List.of("customers", "invoices", "invoice_line_items", "hr_employees", "clinic_patients", "users", "tenants", "customer_tags", "access_audit_events")) assertFalse(out.contains(t), t);
    }

    @Test @DisplayName("It holds the company's records as they were typed, its files, no secret, and nothing of another company")
    void theRecords() throws Exception {
        jdbc.update("INSERT INTO customers (id, tenant_id, name, notes) VALUES (gen_random_uuid(), ?, '=Fresh, \"Fish\"', 'first line' || chr(10) || 'second')", tenant);
        jdbc.update("INSERT INTO customers (id, tenant_id, name) VALUES (gen_random_uuid(), ?, 'Not yours')", other);
        jdbc.update("INSERT INTO hr_employees (id, tenant_id, employee_number, first_name, last_name, start_date, gross_salary, id_number) VALUES (gen_random_uuid(), ?, 'E1', 'Zanele', 'Dube', '2024-01-01', 1, ?)", tenant, EncryptedStringConverter.encode("8001015009087"));
        String key = store.store("tasks/" + tenant, "photo.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));
        jdbc.update("INSERT INTO evidence (id, tenant_id, storage_key" + needed("evidence", "id", "tenant_id", "storage_key") + ") VALUES (gen_random_uuid(), ?, ?" + values("evidence", "id", "tenant_id", "storage_key") + ")", tenant, key);
        Map<String, byte[]> zip = export();

        JsonNode customers = new ObjectMapper().readTree(zip.get("data/crm/customers.json"));
        assertEquals(1, customers.size());
        assertEquals("=Fresh, \"Fish\"", customers.get(0).get("name").asText());
        String csv = new String(zip.get("data/crm/customers.csv"), StandardCharsets.UTF_8);
        assertTrue(csv.contains("\"'=Fresh, \"\"Fish\"\"\""), "a spreadsheet must not run it");
        assertEquals("8001015009087", new ObjectMapper().readTree(zip.get("data/hr/hr_employees.json")).get(0).get("id_number").asText());
        String file = zip.keySet().stream().filter(n -> n.startsWith("files/evidence/")).findFirst().orElseThrow();
        assertEquals("hello", new String(zip.get(file), StandardCharsets.UTF_8));
        String users = new String(zip.get("data/identity/users.json"), StandardCharsets.UTF_8);
        assertFalse(users.contains("password_hash"));
        for (var e : zip.entrySet()) if (e.getKey().endsWith(".json")) assertFalse(new String(e.getValue(), StandardCharsets.UTF_8).contains("Not yours"), e.getKey());
        assertTrue(new String(zip.get("README.txt"), StandardCharsets.UTF_8).contains("Passwords"));
    }

    @Test @DisplayName("One at a time; the link works for five minutes, and after seven days the file is gone")
    void linkAndEnd() throws Exception {
        CompanyExports.Export e = exports.ask(tenant, owner);
        assertRefused("EXPORT_RUNNING", () -> exports.ask(tenant, second));
        assertRefused("EXPORT_NOT_READY", () -> exports.link(tenant, e.id(), owner));
        exports.makeNextNow();
        assertRefused("EXPORT_NOT_READY", () -> exports.link(other, e.id(), owner));
        String code = exports.link(tenant, e.id(), owner).substring("/api/v1/public/company-exports/".length());
        assertNotNull(exports.open(code));
        jdbc.update("UPDATE company_exports SET link_until = now() - interval '1 second' WHERE id = ?", e.id());
        assertRefused("LINK_EXPIRED", () -> exports.open(code));
        List<String> keys = jdbc.queryForList("SELECT storage_key FROM company_export_parts WHERE export_id = ?", String.class, e.id());
        jdbc.update("UPDATE company_exports SET expires_at = now() - interval '1 second' WHERE id = ?", e.id());
        exports.removeOldNow();
        assertEquals("EXPIRED", exports.one(tenant, e.id()).state());
        assertThrows(Exception.class, () -> store.retrieve(keys.get(0)));
    }

    // ── Closing ─────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("A closure can be cancelled until the last moment of the 30 days, and then nothing has changed")
    void cancelled() {
        closures.ask(tenant, owner, "Nkosi Transport", "Sold");
        Closures.Closure c = closures.confirm(tenant, second, "nkosi transport");
        assertEquals("WAITING", c.state());
        assertEquals(30, java.time.Duration.between(c.confirmedAt(), c.closesAt()).toDays());
        closures.closeDueNow();
        assertEquals("ACTIVE", status(tenant));
        // 29 days and 23 hours later.
        jdbc.update("UPDATE company_closures SET confirmed_at = now() - interval '29 days 23 hours', closes_at = now() - interval '29 days 23 hours' + interval '30 days' WHERE id = ?", c.id());
        closures.closeDueNow();
        assertEquals("ACTIVE", status(tenant));
        assertEquals("CANCELLED", closures.cancel(tenant, owner).state());
        jdbc.update("UPDATE company_closures SET confirmed_at = now() - interval '40 days', closes_at = now() - interval '10 days' WHERE id = ?", c.id());
        closures.closeDueNow();
        assertEquals("ACTIVE", status(tenant), "a cancelled one is never carried out");
        assertEquals("ASKED", closures.ask(tenant, owner, "Nkosi Transport", null).state(), "and it can be asked for again");
    }

    @Test @DisplayName("After 30 days the company is closed, nobody can stop it any more, and no record is deleted")
    void closed() {
        jdbc.update("INSERT INTO customers (id, tenant_id, name) VALUES (gen_random_uuid(), ?, 'Stays')", tenant);
        closures.ask(tenant, owner, "Nkosi Transport", null);
        UUID id = closures.confirm(tenant, second, "Nkosi Transport").id();
        jdbc.update("UPDATE company_closures SET confirmed_at = now() - interval '30 days', closes_at = now() WHERE id = ?", id);
        assertRefused("TOO_LATE", () -> closures.cancel(tenant, owner));
        closures.closeDueNow();
        assertEquals("CANCELLED", status(tenant));
        assertEquals("ACTIVE", status(other));
        assertEquals("CLOSED", closures.current(tenant, owner.id()).orElseThrow().state());
        assertEquals(1, count("customers", tenant));
        assertEquals(2, count("users", tenant));
    }

    @Test @DisplayName("An owner asks, someone else confirms; only when there is nobody else may the owner confirm it")
    void twoPeople() {
        Me clerk = person(tenant, "Clerk", false);
        assertRefused("OWNER_ONLY", () -> closures.ask(tenant, clerk, "Nkosi Transport", null));
        assertRefused("NAME_DIFFERS", () -> closures.ask(tenant, owner, "Nkosi", null));
        closures.ask(tenant, owner, "Nkosi Transport", null);
        assertRefused("CLOSURE_OPEN", () -> closures.ask(tenant, second, "Nkosi Transport", null));
        assertRefused("SECOND_PERSON", () -> closures.confirm(tenant, owner, "Nkosi Transport"));
        Me alone = person(other, "Alone", true);
        closures.ask(other, alone, "Elsewhere", null);
        assertTrue(closures.confirm(other, alone, "Elsewhere").onlyOwner(), "and it is marked");
    }

    // ── Retention ───────────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("A dry run counts and changes nothing; a real run needs an adviser, a switch and a second person")
    void retention() {
        jdbc.update("UPDATE retention_rules SET mode = 'DRY_RUN', confirmed_by = NULL");
        jdbc.update("DELETE FROM retention_runs");
        UUID a = admin(), b = admin();
        UUID document = jdbc.queryForObject("SELECT id FROM legal_documents ORDER BY doc_type, version LIMIT 1", UUID.class);
        for (String when : List.of("2 years", "1 day"))
            jdbc.update("INSERT INTO legal_acceptances (id, tenant_id, user_id, document_id, doc_type, version, accepted_at, source, ip_address) SELECT gen_random_uuid(), ?, ?, d.id, d.doc_type, d.version, now() - ?::interval, 'PROMPT', '10.1.1.1' FROM legal_documents d WHERE d.id = ?",
                    tenant, when.equals("1 day") ? owner.id() : second.id(), when, document);
        Retention.Run dry = retention.dryRun(a, "a@handyflow.co.za");
        assertEquals(1, dry.items().stream().filter(i -> i.rule().equals("LEGAL_ADDRESS")).findFirst().orElseThrow().rows());
        assertEquals(2, addresses());
        assertRefused("NOTHING_DUE", () -> retention.ask(a, "a@handyflow.co.za"));
        assertRefused("ADVISER_NEEDED", () -> retention.change(a, "a@handyflow.co.za", "LEGAL_ADDRESS", 12, " ", true));
        retention.change(a, "a@handyflow.co.za", "LEGAL_ADDRESS", 12, "M. Naidoo, attorney, 2 January 2027", true);
        assertRefused("ADVISER_NEEDED", () -> retention.change(a, "a@handyflow.co.za", "LEGAL_ADDRESS", 1, "M. Naidoo, attorney, 2 January 2027", true));
        Retention.Run asked = retention.ask(a, "a@handyflow.co.za");
        assertRefused("SECOND_PERSON", () -> retention.decide(a, "a@handyflow.co.za", asked.id(), true));
        retention.workNow();
        assertEquals(2, addresses(), "nothing before the second person");
        retention.decide(b, "b@handyflow.co.za", asked.id(), true);
        retention.workNow();
        assertEquals(1, addresses());
        assertEquals(2, count("legal_acceptances", tenant), "the acceptance itself stays");
        Retention.Run done = retention.runs().get(0);
        assertEquals("DONE", done.state());
        assertEquals("b@handyflow.co.za", done.decidedBy());
        assertEquals(List.of("LEGAL_ADDRESS"), done.items().stream().map(Retention.Item::rule).toList(), "a rule in dry run removes nothing");
    }

    @Test @DisplayName("Of a closed company only what is due goes; what must stay longer keeps what it points to; an open company is never touched")
    void closedCompany() {
        jdbc.update("UPDATE retention_rules SET mode = 'DRY_RUN', confirmed_by = NULL");
        jdbc.update("DELETE FROM retention_runs");
        for (UUID t : List.of(tenant, other)) {
            jdbc.update("INSERT INTO task_boards (id, tenant_id, name) VALUES (gen_random_uuid(), ?, 'Board')", t);
            UUID customer = UUID.randomUUID();
            jdbc.update("INSERT INTO customers (id, tenant_id, name) VALUES (?, ?, 'With an invoice')", customer, t);
            jdbc.update("INSERT INTO invoices (id, tenant_id, customer_id, invoice_number, status, total, issued_at, due_date) VALUES (gen_random_uuid(), ?, ?, 'INV1', 'ISSUED', 100, now(), current_date)", t, customer);
        }
        closures.ask(tenant, owner, "Nkosi Transport", null);
        UUID id = closures.confirm(tenant, second, "Nkosi Transport").id();
        jdbc.update("UPDATE company_closures SET confirmed_at = now() - interval '15 months', closes_at = now() - interval '14 months' WHERE id = ?", id);
        closures.closeDueNow();
        jdbc.update("UPDATE company_closures SET closed_at = now() - interval '13 months' WHERE id = ?", id);
        retention.change(admin(), "a@handyflow.co.za", "CLOSED_OTHER", 12, "An adviser", true);
        Retention.Run asked = retention.ask(admin(), "a@handyflow.co.za");
        assertTrue(asked.items().stream().allMatch(i -> tenant.equals(i.company())));
        retention.decide(admin(), "b@handyflow.co.za", asked.id(), true);
        retention.workNow();
        Retention.Run done = retention.runs().get(0);
        assertEquals("DONE", done.state(), String.valueOf(done.problem()));
        assertEquals(0, count("task_boards", tenant));
        assertEquals(1, count("invoices", tenant), "tax records have a longer time");
        assertEquals(1, count("customers", tenant), "an invoice that stays keeps its customer");
        assertTrue(done.items().stream().anyMatch(i -> i.what().equals("customers") && i.rows() == 0 && i.kept() != null), "and the certificate says so");
        assertEquals(1, count("task_boards", other));
        assertEquals(1, count("customers", other));
    }

    // ── Breaches ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("A breach closes only when each step is done or explained, and the customer reads what it was told")
    void breach() {
        UUID me = admin();
        Breaches.Breach b = breaches.add(me, "s@handyflow.co.za", new Breaches.New("Wrong attachment sent", "A statement went to another customer's address", Instant.now(), null, "MEDIUM", List.of("FINANCIAL"), 1, "OPERATOR", null, "officer@handyflow.co.za"));
        assertEquals("CONTAINED", b.next());
        assertRefused("STEPS_OPEN", () -> breaches.close(me, "s@handyflow.co.za", b.id()));
        breaches.step(me, "s", b.id(), "CONTAINED", null, "The address was corrected", null, false);
        breaches.step(me, "s", b.id(), "ASSESSED", null, "One statement, one customer", null, false);
        assertRefused("CUSTOMERS_WAIT", () -> breaches.step(me, "s", b.id(), "CUSTOMERS_TOLD", null, "Told by email", null, false));
        breaches.addCompany(me, "s", b.id(), "d-" + tenant);
        assertEquals(List.of(), breaches.notices(tenant), "nothing before it was told");
        assertRefused("CUSTOMERS_WAIT", () -> breaches.step(me, "s", b.id(), "CUSTOMERS_TOLD", null, "Not needed at all", null, true));
        breaches.tellCompany(me, "s", b.id(), tenant, "One of your statements was sent to a wrong address. We corrected the address and asked for the message to be deleted.");
        assertEquals(1, breaches.notices(tenant).size());
        assertEquals(List.of(), breaches.notices(other));
        breaches.step(me, "s", b.id(), "CUSTOMERS_TOLD", null, "Told by email", null, false);
        assertRefused("VALIDATION_FAILED", () -> breaches.step(me, "s", b.id(), "REGULATOR_TOLD", null, "Reported on the portal", null, false));
        breaches.step(me, "s", b.id(), "REGULATOR_TOLD", null, "The customer reports it", null, true);
        breaches.step(me, "s", b.id(), "PEOPLE_TOLD", null, "The customer tells them", null, true);
        breaches.step(me, "s", b.id(), "LEARNED", null, "Addresses are now confirmed", null, false);
        assertEquals("CLOSED", breaches.close(me, "s@handyflow.co.za", b.id()).state());
    }

    // ── AI ──────────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test @DisplayName("AI is off until the company switches it on, and every question is in the log without its words")
    void aiSwitch() {
        TenantId t = TenantId.of(tenant);
        UUID result = UUID.randomUUID();
        AiGateway.Question q = new AiGateway.Question("CLINIC_LAB", "LAB_RESULT", result, "Results of Zanele Dube: HbA1c 7.1", List.of("Zanele Dube"));
        assertFalse(ai.on(t, "CLINIC_LAB"));
        assertRefused("AI_SWITCHED_OFF", () -> ai.ask(t, owner.id(), owner.name(), q));
        ai.turn(t, "CLINIC_LAB", true, owner.id(), owner.name());
        assertTrue(ai.on(t, "CLINIC_LAB"));
        assertFalse(ai.on(TenantId.of(other), "CLINIC_LAB"));
        ai.ask(t, owner.id(), owner.name(), q);   // no key in a test, so it is not answered
        List<Map<String, Object>> log = jdbc.queryForList("SELECT * FROM ai_call_log WHERE tenant_id = ? ORDER BY asked_at", tenant);
        assertEquals(2, log.size());
        assertEquals("REFUSED", log.get(0).get("outcome"));
        assertEquals("Lerato", log.get(1).get("user_name"));
        assertEquals(result, log.get(1).get("record_id"));
        assertEquals(1, log.get(1).get("removed"));
        assertNotNull(log.get(1).get("model"));
        assertFalse(log.toString().contains("HbA1c") || log.toString().contains("Zanele"));
        AiControls.Feature f = controls.features(t).stream().filter(x -> x.about().key().equals("CLINIC_LAB")).findFirst().orElseThrow();
        assertTrue(f.on() && !f.about().provider().isBlank() && !f.about().country().isBlank() && !f.about().purpose().isBlank());
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private Map<String, byte[]> export() throws Exception {
        CompanyExports.Export e = exports.ask(tenant, owner);
        exports.makeNextNow();
        CompanyExports.Export ready = exports.one(tenant, e.id());
        assertEquals("READY", ready.state(), ready.problem());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exports.open(exports.link(tenant, e.id(), owner).substring("/api/v1/public/company-exports/".length())).to(store, out);
        assertEquals(ready.size().intValue(), out.size());
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) { for (ZipEntry z; (z = in.getNextEntry()) != null; ) files.put(z.getName(), in.readAllBytes()); }
        return files;
    }

    private static void assertRefused(String code, Runnable work) { assertEquals(code, assertThrows(HandyFlowException.class, work::run).getErrorCode()); }

    private int count(String table, UUID company) { return jdbc.queryForObject("SELECT count(*)::int FROM " + table + " WHERE tenant_id = ?", Integer.class, company); }

    private int addresses() { return jdbc.queryForObject("SELECT count(*)::int FROM legal_acceptances WHERE tenant_id = ? AND ip_address IS NOT NULL", Integer.class, tenant); }

    private String status(UUID company) { return jdbc.queryForObject("SELECT status FROM tenants WHERE id = ?", String.class, company); }

    /** The other columns that a table insists on, so that this test does not have to know them. */
    private String needed(String table, String... known) { StringBuilder s = new StringBuilder(); insisted(table, known).forEach(c -> s.append(", ").append(c.get("column_name"))); return s.toString(); }

    private String values(String table, String... known) {
        StringBuilder s = new StringBuilder();
        for (Map<String, Object> c : insisted(table, known)) s.append(", ").append(switch (String.valueOf(c.get("data_type"))) {
            case "uuid" -> "gen_random_uuid()";
            case "boolean" -> "false";
            case "integer", "bigint", "numeric" -> "1";
            case "date" -> "current_date";
            case "timestamp with time zone", "timestamp without time zone" -> "now()";
            default -> "'x'";
        });
        return s.toString();
    }

    private List<Map<String, Object>> insisted(String table, String... known) {
        return jdbc.queryForList("SELECT column_name, data_type FROM information_schema.columns WHERE table_schema = 'public' AND table_name = ? AND is_nullable = 'NO' AND column_default IS NULL AND column_name <> ALL(string_to_array(?, ',')) ORDER BY ordinal_position", table, String.join(",", known));
    }

    private UUID admin() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO admin_users (id, email, password_hash, full_name, role) VALUES (?, ?, 'x', 'Somebody', 'SUPERADMIN')", id, id + "@handyflow.co.za");
        return id;
    }

    private UUID company(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')", id, id, name, "d-" + id, id + "@example.com");
        jdbc.update("INSERT INTO roles (id, tenant_id, name, system_key) VALUES (gen_random_uuid(), ?, 'OWNER', 'OWNER')", id);
        jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT r.id, p.id FROM roles r, permissions p WHERE r.tenant_id = ? AND p.name = 'PRIVACY_MANAGE'", id);
        return id;
    }

    private Me person(UUID company, String name, boolean isOwner) {
        UUID u = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name) VALUES (?, ?, ?, 'x', ?, 'Test')", u, company, u + "@example.com", name);
        if (isOwner) jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE tenant_id = ? AND system_key = 'OWNER'", u, company);
        return new Me(u, name);
    }
}
