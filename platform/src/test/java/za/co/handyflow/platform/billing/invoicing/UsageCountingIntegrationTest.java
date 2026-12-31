package za.co.handyflow.platform.billing.invoicing;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Kind;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Request;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** What is counted for each module, what of it is charged, and who is not a platform seat because a module's seat is paid for. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class UsageCountingIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    /** Stands still until a test moves it. */
    static class TestClock extends Clock {
        volatile Instant now = Instant.parse("2027-02-01T04:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
        void to(String local) { now = LocalDateTime.parse(local).atZone(ZoneId.of("Africa/Johannesburg")).toInstant(); }
    }

    static class Post extends EmailService {
        final List<String> sent = new ArrayList<>();
        Post() { super(null); }
        @Override public void send(String to, String subject, String html) { sent.add(to + "|" + html); }
    }

    @TestConfiguration
    static class Beans {
        @Bean @Primary TestClock testClock() { return new TestClock(); }
        @Bean @Primary Post post() { return new Post(); }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired TestClock clock;
    @Autowired Post post;
    @Autowired UsageCounting counting;
    @Autowired PlatformSeats seats;
    @Autowired ModuleUsage usage;
    @Autowired InvoiceEngine engine;
    @Autowired MonthlyBillingRun run;
    @Autowired SubscriptionInvoices invoices;
    @Autowired ChangeService changes;

    static final YearMonth FEB = YearMonth.of(2027, 2), MAR = YearMonth.of(2027, 3), APR = YearMonth.of(2027, 4);
    static final String IN_FEB = "2027-02-10 09:00+02", IN_MAR = "2027-03-01 00:01+02", IN_JAN = "2027-01-31 23:59+02";

    final UUID zeta = UUID.randomUUID(), other = UUID.randomUUID(), any = UUID.randomUUID();
    Actor ann;

    @BeforeEach void twoCompanies() {
        clock.to("2027-02-10T09:00");
        post.sent.clear();
        UUID p = UUID.randomUUID();
        jdbc.update("INSERT INTO admin_users (id, email, password_hash, full_name, role, active) VALUES (?, ?, '!', 'Ann', 'SUPERADMIN', TRUE)", p, p + "@handyflow.co.za");
        ann = new Actor(p, p + "@handyflow.co.za");
        // The pilot prices, approved here only to test what they do.
        jdbc.update("UPDATE module_tier_prices SET approved = TRUE, approved_by = ?, approved_at = NOW() WHERE NOT approved AND amount IS NOT NULL", p);
        jdbc.update("UPDATE subscriptions SET status = 'CANCELLED', past_due_since = NULL");
        jdbc.update("DELETE FROM admin_notifications");
        company(zeta, "Zeta"); company(other, "Other");
    }

    @AfterEach void notApprovedAgain() { jdbc.update("UPDATE module_tier_prices SET approved = FALSE, approved_by = NULL, approved_at = NULL WHERE approved_by = ?", ann.id()); }

    private void company(UUID t, String name) {
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')", t, t, name, "u" + t, t + "@example.com");
        jdbc.update("INSERT INTO subscriptions (tenant_id, plan_id, status, current_period_end) SELECT ?, id, 'ACTIVE', NOW() + interval '30 days' FROM plans WHERE name = 'ESSENTIAL'", t);
    }

    private void has(UUID t, String module, String status, String since) {
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at, trial_ends_at) VALUES (?, ?, ?, ?::timestamp, CASE WHEN ? = 'TRIAL' THEN TIMESTAMP '2027-12-01' END)", t, module, status, since, status);
    }

    private void onTier(UUID t, String module, String tier) {
        jdbc.update("INSERT INTO tenant_module_subscriptions (tenant_id, module_key, tier_code, billing_period, effective_from, price_id, price_snapshot, change_kind, unit_name, unit_amount, units_included) "
                + "SELECT ?, module_key, tier_code, 'MONTHLY', DATE '2027-01-01', id, amount, 'NEW', unit_name, unit_amount, units_included FROM module_tier_prices WHERE module_key = ? AND tier_code = ? AND billing_period = 'MONTHLY'", t, module, tier);
    }

    private void paid(UUID t, String module, String tier) { has(t, module, "ACTIVE", "2026-11-10 08:00"); onTier(t, module, tier); }

    /** A row with only the columns that matter; what else the table insists on is filled in, and the records it points to need not exist. */
    private UUID row(String table, Object... pairs) {
        Map<String, Object> v = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) v.put((String) pairs[i], pairs[i + 1]);
        UUID id = UUID.randomUUID();
        List<String> types = new ArrayList<>();
        for (Map<String, Object> c : jdbc.queryForList("SELECT column_name AS name, udt_name AS type, is_nullable = 'NO' AND column_default IS NULL AS must FROM information_schema.columns WHERE table_schema = 'public' AND table_name = ? AND is_generated = 'NEVER'", table)) {
            String name = (String) c.get("name"), type = (String) c.get("type");
            if (name.equals("id")) v.put(name, id);
            if (Boolean.TRUE.equals(c.get("must"))) v.putIfAbsent(name, switch (type) { case "uuid" -> UUID.randomUUID(); case "date" -> "2027-02-01"; case "timestamptz", "timestamp" -> IN_FEB; case "varchar", "text", "bpchar" -> id.toString().substring(0, 8); default -> "0"; });
            types.add(name + " " + type);
        }
        String marks = String.join(", ", v.keySet().stream().map(k -> "?::" + types.stream().filter(x -> x.startsWith(k + " ")).findFirst().orElseThrow().substring(k.length() + 1)).toList());
        tx.executeWithoutResult(s -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.update("INSERT INTO " + table + " (" + String.join(", ", v.keySet()) + ") VALUES (" + marks + ")", v.values().stream().map(x -> x == null ? null : x.toString()).toArray());
        });
        return id;
    }

    private UUID person(UUID t, String type) { return row("users", "tenant_id", t, "email", UUID.randomUUID() + "@example.com", "status", "ACTIVE", "member_type", type); }
    private void clients(UUID t, int n) { for (int i = 0; i < n; i++) row("acc_clients", "tenant_id", t, "entity_type", "PTY_LTD", "created_at", "2027-02-10 09:00"); }
    private void recruiting(UUID t, UUID who, String at) { row("reca_applications", "tenant_id", t, "created_by", who, "created_at", at); }
    private int count(String module, YearMonth m) { return counting.of(module).count(zeta, m).quantity(); }

    /** The lines of the month's invoice: kind, quantity, gross, discount, net. */
    private List<String> lines(UUID t, YearMonth month) {
        return jdbc.query("SELECT l.kind || ' ' || COALESCE(l.module_key, '-') || ' ' || l.quantity || ' ' || l.gross || ' ' || l.discount_amount || ' ' || l.net FROM billing_invoice_lines l JOIN billing_invoices i ON i.id = l.invoice_id "
                + "WHERE i.tenant_id = ? AND i.period_start = ? AND i.status <> 'VOID' ORDER BY l.line_no", (rs, i) -> rs.getString(1), t, java.sql.Date.valueOf(month.atDay(1)));
    }
    private String description(UUID t, String kind) { return jdbc.queryForObject("SELECT l.description FROM billing_invoice_lines l JOIN billing_invoices i ON i.id = l.invoice_id WHERE i.tenant_id = ? AND l.kind = ? AND i.status <> 'VOID'", String.class, t, kind); }
    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    // ── What counts ──────────────────────────────────────────────────────────────

    @Test @DisplayName("Clients, entities, cases and audits: the ones that are live at the end of the month, of this company only")
    void recordsThatCount() {
        clients(zeta, 2); clients(other, 5);
        row("acc_clients", "tenant_id", zeta, "entity_type", "PTY_LTD", "created_at", "2027-02-10 09:00", "active", false);
        row("acc_clients", "tenant_id", zeta, "entity_type", "PTY_LTD", "created_at", "2027-02-10 09:00", "deleted_at", "2027-02-11 09:00");
        for (String stage : List.of("ONBOARDING", "OFFBOARDING", "PAUSED", "CLOSED")) row("acc_client_lifecycle", "tenant_id", zeta, "stage", stage, "client_id", row("acc_clients", "tenant_id", zeta, "entity_type", "PTY_LTD", "created_at", "2027-02-10 09:00"));
        assertEquals(4, count("accountant", FEB));

        for (String s : List.of("ACTIVE", "ACTIVE", "INACTIVE")) row("booka_agency_clients", "tenant_id", zeta, "status", s, "created_at", IN_FEB);
        row("booka_agency_clients", "tenant_id", zeta, "status", "ACTIVE", "created_at", IN_MAR);
        assertEquals(2, count("bookingagency", FEB));
        assertEquals(3, count("bookingagency", MAR));

        for (String s : List.of("OPEN", "DISPUTED", "SETTLED", "WRITTEN_OFF", "CLOSED")) row("debtcollection_cases", "tenant_id", zeta, "status", s, "created_at", IN_FEB);
        assertEquals(2, count("debtcollection", FEB));

        for (String s : List.of("ACTIVE", "DORMANT", "SOLD")) row("legal_entities", "tenant_id", zeta, "status", s, "entity_type", "COMPANY", "created_at", IN_FEB);
        assertEquals(1, count("legalcompliance", FEB));

        row("external_audit_engagements", "tenant_id", zeta, "status", "ACTIVE", "started_at", IN_FEB);
        row("external_audit_engagements", "tenant_id", zeta, "status", "ARCHIVED", "started_at", "2026-03-01 00:00+02");
        row("external_audit_engagements", "tenant_id", zeta, "status", "COMPLETED", "started_at", "2026-02-28 23:00+02");
        row("external_audit_engagements", "tenant_id", zeta, "status", "PLANNED", "started_at", null);
        assertEquals(2, count("externalaudit", FEB), "started in the twelve months up to the end of February");
    }

    @Test @DisplayName("Employees paid: once each, by the day the run was finalised, without reversed runs")
    void employeesPaid() {
        UUID thandi = UUID.randomUUID(), pieter = UUID.randomUUID(), late = UUID.randomUUID();
        UUID first = row("pay_runs", "tenant_id", zeta, "status", "FINALISED", "finalised_at", IN_FEB), second = row("pay_runs", "tenant_id", zeta, "status", "FINALISED", "finalised_at", "2027-02-25 09:00+02"),
                reversed = row("pay_runs", "tenant_id", zeta, "status", "REVERSED", "finalised_at", IN_FEB), march = row("pay_runs", "tenant_id", zeta, "status", "FINALISED", "finalised_at", IN_MAR, "pay_date", "2027-02-25");
        for (UUID r : List.of(first, second)) for (UUID e : List.of(thandi, pieter)) row("pay_payslips", "tenant_id", zeta, "pay_run_id", r, "pay_employee_id", e);
        row("pay_payslips", "tenant_id", zeta, "pay_run_id", reversed, "pay_employee_id", UUID.randomUUID());
        row("pay_payslips", "tenant_id", zeta, "pay_run_id", march, "pay_employee_id", late);
        assertEquals(2, count("payrollbureau", FEB));
        assertEquals(1, count("payrollbureau", MAR), "a February run that was finished in March is not lost");
    }

    @Test @DisplayName("People: practitioners, collectors, auditors on a running audit and recruiters who worked")
    void peopleWhoCount() {
        UUID a = person(zeta, "STAFF"), b = person(zeta, "STAFF"), stranger = person(other, "STAFF");
        row("ap_members", "tenant_id", zeta, "user_id", a, "role", "ENGAGEMENT_PARTNER");
        row("ap_members", "tenant_id", zeta, "user_id", b, "role", "READ_ONLY_INSPECTOR");
        assertEquals(Set.of(a), counting.of("auditpractice").count(zeta, FEB).records());

        row("collagency_collectors", "tenant_id", zeta, "user_id", a, "created_at", IN_FEB);
        row("collagency_collectors", "tenant_id", zeta, "created_at", IN_FEB);
        row("collagency_collectors", "tenant_id", zeta, "user_id", b, "active", false, "created_at", IN_FEB);
        var collectors = counting.of("collectionsagency").count(zeta, FEB);
        assertEquals(2, collectors.quantity(), "one of them has no sign-in and is charged as a collector all the same");
        assertEquals(Set.of(a), collectors.records());

        UUID open = row("audit_engagements", "tenant_id", zeta, "status", "FIELDWORK"), done = row("audit_engagements", "tenant_id", zeta, "status", "CLOSED"), report = row("audit_engagements", "tenant_id", zeta, "status", "REPORTING");
        for (UUID e : List.of(open, report)) row("audit_engagement_assignments", "tenant_id", zeta, "engagement_id", e, "user_id", a, "assigned_at", IN_FEB);
        row("audit_engagement_assignments", "tenant_id", zeta, "engagement_id", done, "user_id", b, "assigned_at", IN_FEB);
        assertEquals(Set.of(a), counting.of("internal-audit").count(zeta, FEB).records());

        recruiting(zeta, a, IN_FEB); recruiting(zeta, a, IN_FEB); recruiting(zeta, b, IN_JAN); recruiting(zeta, stranger, IN_FEB);
        row("reca_placement_stage_history", "placement_id", row("reca_placements", "tenant_id", zeta, "submitted_at", IN_JAN), "changed_by", b, "changed_at", IN_FEB);
        assertEquals(Set.of(a, b), counting.of("recruitmentagency").count(zeta, FEB).records());
    }

    // ── What is charged ──────────────────────────────────────────────────────────

    @Test @DisplayName("Three clients above twenty are charged a month later, on their own line and without the discount on the module")
    void extraUnits() {
        paid(zeta, "accountant", "ENTRY");
        for (String m : List.of("fuel", "fleet")) has(zeta, m, "ACTIVE", "2026-11-10 08:00");   // three modules: a volume discount
        clients(zeta, 23);
        clock.to("2027-03-01T00:05");
        var s = counting.run(FEB);
        assertTrue(s.failed().isEmpty());
        assertEquals(1, s.counted());
        clients(zeta, 9);   // after the count: March's business
        clock.to("2027-03-01T06:00");
        assertEquals(1, run.run(MAR).made());
        List<String> lines = lines(zeta, MAR);
        assertTrue(lines.contains("MODULE accountant 1 499.00 24.95 474.05"), lines.toString());
        assertTrue(lines.contains("UNITS accountant 3 60.00 0.00 60.00"), lines.toString());
        assertTrue(description(zeta, "UNITS").endsWith("extra active clients in February 2027 (23 counted, 20 included)"), description(zeta, "UNITS"));

        refused("INVOICE_EXISTS", () -> engine.monthly(zeta, MAR, ann));
        assertEquals(0, counting.run(FEB).counted());
        refused("READING_INVOICED", () -> counting.enter("u" + zeta, "accountant", FEB, 21, ann));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE billing_meter_readings SET quantity = 21 WHERE tenant_id = ?", zeta));

        // The next month charges its own number and not February's again.
        clock.to("2027-04-01T06:00");
        run.run(APR);
        assertTrue(lines(zeta, APR).contains("UNITS accountant 12 240.00 0.00 240.00"), lines(zeta, APR).toString());
        assertEquals(1, lines(zeta, APR).stream().filter(l -> l.startsWith("UNITS")).count());
    }

    @Test @DisplayName("After the invoice is voided a wrong number can be corrected, and the new invoice uses it")
    void correction() {
        paid(zeta, "accountant", "ENTRY"); clients(zeta, 23);
        clock.to("2027-03-01T06:00");
        run.run(MAR);
        invoices.voidInvoice(jdbc.queryForObject("SELECT id FROM billing_invoices WHERE tenant_id = ?", UUID.class, zeta), ann);
        counting.enter("u" + zeta, "accountant", FEB, 21, ann);
        engine.monthly(zeta, MAR, ann);
        assertTrue(lines(zeta, MAR).contains("UNITS accountant 1 20.00 0.00 20.00"), lines(zeta, MAR).toString());
        assertEquals("23", jdbc.queryForObject("SELECT details ->> 'before' FROM admin_audit_log WHERE action = 'RECORD_USAGE' AND target_id = ?", String.class, "u" + zeta));
        refused("MONTH_NOT_OVER", () -> counting.enter("u" + zeta, "accountant", MAR, 1, ann));
        refused("QUANTITY_NEGATIVE", () -> counting.enter("u" + zeta, "accountant", FEB, -1, ann));
        refused("NOT_FOUND", () -> counting.enter("u" + other, "accountant", FEB, 1, ann));
    }

    @Test @DisplayName("When counting fails there is no invoice, not one that is too low; other companies get theirs, and a number by hand solves it")
    void noNumberIsNotZero() {
        paid(zeta, "accountant", "ENTRY"); clients(zeta, 23);
        paid(other, "debtcollection", "ENTRY");
        clock.to("2027-03-01T06:00");
        jdbc.execute("ALTER TABLE acc_client_lifecycle RENAME TO acc_client_lifecycle_away");
        try {
            var s = run.run(MAR);
            assertEquals(1, s.made());
            assertEquals(1, s.failed().size());
            assertTrue(s.failed().get(0).startsWith("Zeta: The usage of accountant in February 2027 was not counted"), s.failed().toString());
            refused("USAGE_MISSING", () -> engine.monthly(zeta, MAR, ann));
            var missing = counting.list(FEB).get(0);
            assertEquals("accountant", missing.moduleKey());
            assertNull(missing.quantity());
            assertTrue(missing.stops());
            assertEquals(1, run.waiting(MAR).size());
            assertNull(usage.of(zeta).get(0).used(), "the screen says that it is not known, not zero");
        } finally { jdbc.execute("ALTER TABLE acc_client_lifecycle_away RENAME TO acc_client_lifecycle"); }
        counting.enter("u" + zeta, "accountant", FEB, 22, ann);
        engine.monthly(zeta, MAR, ann);
        assertTrue(lines(zeta, MAR).contains("UNITS accountant 2 40.00 0.00 40.00"));
        assertTrue(run.waiting(MAR).isEmpty());
    }

    @Test @DisplayName("A trial and a module without a tier are counted for information and never charged")
    void countedForInformation() {
        has(zeta, "accountant", "TRIAL", "2027-02-05 08:00"); clients(zeta, 40);
        has(other, "accountant", "ACTIVE", "2027-02-05 08:00"); clients(other, 40);
        clock.to("2027-03-01T06:00");
        run.run(MAR);
        for (UUID t : List.of(zeta, other)) {
            assertEquals(40, jdbc.queryForObject("SELECT quantity FROM billing_meter_readings WHERE tenant_id = ? AND NOT charge", Integer.class, t));
            assertTrue(lines(t, MAR).stream().noneMatch(l -> l.startsWith("UNITS")));
        }
    }

    @Test @DisplayName("A module taken halfway through the month pays its extra units for those days; one that was given up still owes its last month")
    void partOfAMonth() {
        has(zeta, "accountant", "ACTIVE", "2027-02-15 08:00"); onTier(zeta, "accountant", "ENTRY"); clients(zeta, 24);
        paid(other, "accountant", "ENTRY"); clients(other, 21);
        jdbc.update("UPDATE tenant_modules SET status = 'CANCELLED', cancelled_at = TIMESTAMP '2027-02-12 08:00', access_until = TIMESTAMP '2027-03-01 00:00' WHERE tenant_id = ? AND module_key = 'accountant'", other);
        jdbc.update("UPDATE tenant_module_subscriptions SET effective_to = DATE '2027-03-01', cancelled = TRUE WHERE tenant_id = ?", other);
        clock.to("2027-03-01T06:00");
        run.run(MAR);
        assertTrue(lines(zeta, MAR).contains("UNITS accountant 4 40.00 0.00 40.00"), lines(zeta, MAR).toString());   // 4 x R20, 14 of 28 days
        assertEquals(List.of("UNITS accountant 1 20.00 0.00 20.00"), lines(other, MAR));
    }

    // ── Seats ────────────────────────────────────────────────────────────────────

    @Test @DisplayName("Whoever has a paid seat in a module is not a platform seat, once, and is one again when the module goes")
    void peoplePaidForByAModule() {
        paid(zeta, "platform", "STARTER");   // five included, R129 for one more
        List<UUID> people = new ArrayList<>();
        for (int i = 0; i < 9; i++) people.add(person(zeta, "STAFF"));
        person(zeta, "WORKER");
        paid(zeta, "recruitmentagency", "GROWTH");
        paid(zeta, "collectionsagency", "ENTRY");
        for (int i = 0; i < 3; i++) recruiting(zeta, people.get(i), IN_FEB);
        row("collagency_collectors", "tenant_id", zeta, "user_id", people.get(0), "created_at", IN_FEB);   // a recruiter as well
        assertEquals("Seats[active=9, covered=3, byModule={collectionsagency=1, recruitmentagency=3}]", sorted(seats.now(zeta)));

        clock.to("2027-03-01T06:00");
        run.run(MAR);
        assertEquals(6, seats.now(zeta).billable(), "on the 1st nobody has worked yet; the count of February holds");
        assertTrue(lines(zeta, MAR).stream().anyMatch(l -> l.startsWith("SEATS") && l.contains(" 1 129.00 ")), lines(zeta, MAR).toString());
        assertTrue(description(zeta, "SEATS").contains("6 in use, 5 included; 3 people are paid for as a seat in "), description(zeta, "SEATS"));
        // Who it was stays known: the history of the exemption.
        assertEquals(3, jdbc.queryForObject("SELECT cardinality(counted) FROM billing_meter_readings WHERE tenant_id = ? AND module_key = 'recruitmentagency'", Integer.class, zeta));

        jdbc.update("UPDATE tenant_modules SET status = 'CANCELLED', access_until = TIMESTAMP '2027-03-02 00:00' WHERE tenant_id = ? AND module_key = 'recruitmentagency'", zeta);
        clock.to("2027-03-05T06:00");
        assertEquals(8, seats.now(zeta).billable());
    }

    private static String sorted(za.co.handyflow.platform.shared.SeatCount.Seats s) { return new za.co.handyflow.platform.shared.SeatCount.Seats(s.active(), s.covered(), new java.util.TreeMap<>(s.byModule())).toString(); }

    @Test @DisplayName("In a trial, without a tier, or above what a fixed tier covers nobody is left out")
    void seatsThatAreNotPaidFor() {
        List<UUID> people = new ArrayList<>();
        for (int i = 0; i < 4; i++) { people.add(person(zeta, "STAFF")); recruiting(zeta, people.get(i), IN_FEB); }
        has(zeta, "recruitmentagency", "TRIAL", "2027-02-01 08:00");
        assertEquals(4, seats.now(zeta).billable());
        jdbc.update("UPDATE tenant_modules SET status = 'ACTIVE' WHERE tenant_id = ?", zeta);
        assertEquals(4, seats.now(zeta).billable(), "active at R0 is not paid");
        onTier(zeta, "recruitmentagency", "ENTRY");
        assertEquals(0, seats.now(zeta).billable(), "one included, three charged by the module");
        jdbc.update("UPDATE tenant_module_subscriptions SET unit_amount = NULL, units_included = 3 WHERE tenant_id = ? AND module_key = 'recruitmentagency'", zeta);
        assertEquals(1, seats.now(zeta).billable(), "three are paid for and no more can be");
        assertEquals(0, seats.now(other).active());
    }

    // ── What the company sees ────────────────────────────────────────────────────

    @Test @DisplayName("The screen shows the number, its cost and a cheaper tier")
    void onTheScreen() {
        paid(zeta, "accountant", "ENTRY"); clients(zeta, 75);
        ModuleUsage.Usage u = usage.of(zeta).get(0);
        assertEquals(75, u.used());
        assertEquals(20, u.included());
        assertEquals("1100.00", u.extra().exVat());
        assertEquals("GROWTH", u.cheaper().tierCode());
        assertEquals("409.00", u.cheaper().saves().exVat());   // 499 + 55 x 20 against 1 190
        assertTrue(usage.of(other).isEmpty());
    }

    @Test @DisplayName("Told at 80, 90 and 100%, once each; nothing is closed")
    void notices() {
        paid(zeta, "accountant", "ENTRY"); clients(zeta, 15);
        assertEquals(0, usage.tell());
        clients(zeta, 1);
        assertEquals(1, usage.tell());
        assertEquals(0, usage.tell());
        clients(zeta, 6);
        assertEquals(1, usage.tell());
        assertEquals(2, post.sent.size());
        assertTrue(post.sent.get(1).startsWith(zeta + "@example.com|") && post.sent.get(1).contains("22 active clients, 20 included"), post.sent.get(1));
        clock.to("2027-03-10T07:20");
        assertEquals(1, usage.tell(), "a new month");
    }

    @Test @DisplayName("Before a change: people without field workers, and what the units above the new tier would cost")
    void beforeAChange() {
        paid(zeta, "accountant", "GROWTH"); clients(zeta, 23);
        for (int i = 0; i < 2; i++) person(zeta, "STAFF");
        person(zeta, "WORKER");
        UUID user = person(zeta, "STAFF");
        var down = changes.preview(zeta, List.of(new Request(Kind.CHANGE_TIER, "accountant", "ENTRY", null, null, null)), user).impact();
        assertEquals(1, down.size());
        assertEquals("UNITS 23 20 60.00", down.get(0).kind() + " " + down.get(0).used() + " " + down.get(0).limit() + " " + down.get(0).extra().exVat());
    }
}
