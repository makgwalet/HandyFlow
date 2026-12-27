package za.co.handyflow.platform.billing.invoicing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.billing.application.internal.SubscriptionService;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Kind;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Request;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The billing engine against a real database: repeated runs, two servers, two months with a fixed clock, changes, overdue and payment.
 * Needs Docker; skipped, not failed, without it. See docs/billing/BILLING_ENGINE.md for how it was run where it was written.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class BillingEngineIntegrationTest {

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
        /** South African time, for example "2027-02-15T09:00". */
        void to(String local) { now = LocalDateTime.parse(local).atZone(ZoneId.of("Africa/Johannesburg")).toInstant(); }
    }

    @TestConfiguration
    static class FixedClock {
        @Bean @Primary TestClock testClock() { return new TestClock(); }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired TestClock clock;
    @Autowired InvoiceEngine engine;
    @Autowired SubscriptionInvoices invoices;
    @Autowired MonthlyBillingRun run;
    @Autowired ChangeService changes;
    @Autowired BillingOverview overview;
    @Autowired SubscriptionEvents events;
    @Autowired PlatformStaffFacade staff;
    @Autowired SchedulerLease lease;
    @Autowired SubscriptionService subscriptions;

    static final YearMonth FEB = YearMonth.of(2027, 2), MAR = YearMonth.of(2027, 3);

    final UUID id = UUID.randomUUID(), user = UUID.randomUUID();
    final String slug = "b" + id.toString().substring(0, 8);
    Actor ann, ben;

    @BeforeEach void aPayingCompany() {
        clock.to("2027-02-01T06:00");
        ann = person("ann", "SUPERADMIN");
        ben = person("ben", "FINANCE");
        jdbc.update("UPDATE module_tier_prices SET approved = TRUE, approved_by = ?, approved_at = NOW() WHERE module_key LIKE 'platform%' AND NOT approved", ann.id());
        // Each test looks at its own company only.
        jdbc.update("UPDATE subscriptions SET status = 'CANCELLED', past_due_since = NULL");
        jdbc.update("DELETE FROM admin_notifications");
        company(id, slug);
    }

    private Actor person(String name, String role) {
        UUID p = UUID.randomUUID();
        jdbc.update("INSERT INTO admin_users (id, email, password_hash, full_name, role, active) VALUES (?, ?, '!', ?, ?, TRUE)", p, name + p + "@handyflow.co.za", name, role);
        return new Actor(p, name + p + "@handyflow.co.za");
    }

    private void company(UUID t, String s) {
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')", t, t, "Zeta " + s, s, s + "@example.com");
        jdbc.update("INSERT INTO subscriptions (tenant_id, plan_id, status, current_period_end) SELECT ?, id, 'ACTIVE', NOW() + interval '30 days' FROM plans WHERE name = 'ESSENTIAL'", t);
    }

    private void has(String... keys) {
        for (String k : keys) jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at) VALUES (?, ?, 'ACTIVE', TIMESTAMP '2026-11-10 08:00')", id, k);
    }

    /** Had its trial before, so taking it again is paid from the first day. */
    private void tried(String key) {
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at, trial_ends_at, access_until, cancelled_at) VALUES (?, ?, 'CANCELLED', TIMESTAMP '2026-10-01 08:00', TIMESTAMP '2026-10-31 08:00', TIMESTAMP '2026-10-31 08:00', TIMESTAMP '2026-10-31 08:00')", id, key);
    }

    private void onTier(String tier) {
        jdbc.update("INSERT INTO tenant_module_subscriptions (tenant_id, module_key, tier_code, billing_period, effective_from, price_id, price_snapshot, change_kind) SELECT ?, 'platform', tier_code, 'MONTHLY', DATE '2027-01-01', id, amount, 'NEW' FROM module_tier_prices WHERE module_key = 'platform' AND tier_code = ? AND billing_period = 'MONTHLY'", id, tier);
        jdbc.update("UPDATE tenants SET usage_tier = ? WHERE id = ?", tier, id);
    }

    private ChangeService.Result change(Request... c) { return changes.confirm(id, changes.preview(id, List.of(c), user).quoteId(), user); }
    private static Request of(Kind k, String module, String tier, String plan) { return new Request(k, module, tier, plan, null, null); }

    private UUID invoice(String month) { return jdbc.queryForObject("SELECT id FROM billing_invoices WHERE tenant_id = ? AND kind = 'MONTHLY' AND status <> 'VOID' AND period_start = ?::date", UUID.class, id, month + "-01"); }
    private int count(String where) { return jdbc.queryForObject("SELECT count(*) FROM billing_invoices WHERE tenant_id = ? AND " + where, Integer.class, id); }
    private String text(String sql) { return jdbc.queryForObject(sql, String.class, id); }
    private String status() { return text("SELECT status FROM subscriptions WHERE tenant_id = ?"); }
    private Object total(UUID invoice) { return invoices.get(invoice).get("total"); }
    private Overdue overdue(boolean on) { return new Overdue(jdbc, tx, lease, engine, new BillingSettings(false, on, 30), events, staff, clock); }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static String code(Runnable r) { return assertThrows(HandyFlowException.class, r::run).getErrorCode(); }

    // ── The monthly run ──────────────────────────────────────────────────────────

    @Test @DisplayName("The run makes a draft with the tier, modules and discount, signed by the system; a second run makes nothing")
    void runTwice() {
        onTier("GROWTH");
        has("fleet", "hr", "accounting");
        MonthlyBillingRun.Summary first = run.run(FEB);
        assertEquals(1, first.made());
        assertEquals(List.of(), first.failed());
        Map<String, Object> inv = invoices.get(invoice("2027-02"));
        assertEquals("DRAFT", inv.get("status"));
        assertEquals(d("2626.15"), inv.get("subtotal"));
        assertEquals(d("393.92"), inv.get("vat_amount"));
        assertEquals(d("3020.07"), inv.get("total"));
        assertEquals(PlatformStaffFacade.SYSTEM_EMAIL, inv.get("generated_by_email"));
        assertEquals(0, run.run(FEB).made());
        assertEquals(1, count("TRUE"));
        assertEquals("INVOICE_EXISTS", code(() -> engine.monthly(id, FEB, ann)));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM admin_notifications WHERE title = 'Invoices for February 2027' AND body LIKE ?", Integer.class, "1 invoice, R3020.07 including VAT. They are drafts%"));
        assertEquals(List.of(), invoices.forCompany(id, 0, 20));   // a draft is not shown to the company
    }

    @Test @DisplayName("Two servers at the same moment: one invoice, no failure")
    void twoServers() throws Exception {
        onTier("GROWTH");
        has("fleet");
        CountDownLatch go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(4)) {
            List<Future<MonthlyBillingRun.Summary>> all = new ArrayList<>();
            for (int i = 0; i < 4; i++) all.add(pool.submit(() -> { go.await(); return run.run(FEB); }));
            go.countDown();
            int made = 0;
            for (var f : all) { made += f.get().made(); assertEquals(List.of(), f.get().failed()); }
            assertEquals(1, made);
        }
        assertEquals(1, count("TRUE"));
    }

    @Test @DisplayName("Trials, suspended companies and companies with nothing to pay get no invoice; one that fails does not stop the others")
    void whoIsCharged() {
        jdbc.update("UPDATE subscriptions SET status = 'PILOT' WHERE tenant_id = ?", id);
        has("fleet");
        assertEquals(0, run.run(FEB).made());
        jdbc.update("UPDATE subscriptions SET status = 'ACTIVE' WHERE tenant_id = ?", id);
        jdbc.update("UPDATE tenants SET status = 'SUSPENDED' WHERE id = ?", id);
        assertEquals(0, run.run(FEB).made());
        jdbc.update("UPDATE tenants SET status = 'ACTIVE' WHERE id = ?", id);
        UUID empty = UUID.randomUUID();
        company(empty, "e" + empty.toString().substring(0, 8));
        MonthlyBillingRun.Summary s = run.run(FEB);
        assertEquals(1, s.made());
        assertEquals(1, s.nothingToCharge());
    }

    @Test @DisplayName("Extra seats are active people above the included number; extra workers come from last month's reading; a price change does not reach an agreed price")
    void seatsWorkersAndSnapshot() {
        onTier("STARTER");
        for (int i = 0; i < 7; i++) jdbc.update("INSERT INTO users (tenant_id, email, password_hash, first_name, last_name, status) VALUES (?, ?, 'x', 'a', 'b', ?)", id, i + slug + "@x.co", i < 6 ? "ACTIVE" : "INACTIVE");
        invoices.recordActiveWorkers(slug, YearMonth.of(2027, 1), 8, ann);
        engine.monthly(id, FEB, ann);
        assertEquals(List.of("0.00", "129.00", "87.00"), jdbc.queryForList("SELECT l.net::text FROM billing_invoice_lines l WHERE invoice_id = ? ORDER BY line_no", String.class, invoice("2027-02")));

        jdbc.update("UPDATE tenant_module_subscriptions SET price_snapshot = 100 WHERE tenant_id = ?", id);
        engine.monthly(id, MAR, ann);   // no reading for February: no workers
        assertEquals(d("229.00"), invoices.get(invoice("2027-03")).get("subtotal"));

        // Field workers who used an app count once however many days and apps, hold no seat, and somebody with a seat is not counted again.
        for (int i = 0; i < 7; i++) {
            UUID w = UUID.randomUUID();
            jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, status, member_type) VALUES (?, ?, ?, '!', 'a', 'b', 'ACTIVE', 'WORKER')", w, id, "worker-" + w + "@worker.invalid");
            for (String day : List.of("2027-03-01", "2027-03-31", "2027-04-01")) jdbc.update("INSERT INTO worker_activity_days (tenant_id, membership_id, app, day) VALUES (?, ?, 'fuel-driver', ?::date), (?, ?, 'other', ?::date)", id, w, day, id, w, day);
        }
        jdbc.update("INSERT INTO worker_activity_days (tenant_id, membership_id, app, day) SELECT ?, id, 'fuel-driver', DATE '2027-03-05' FROM users WHERE tenant_id = ? AND member_type = 'STAFF'", id, id);
        engine.monthly(id, MAR.plusMonths(1), ann);
        assertEquals(d("287.00"), invoices.get(invoice("2027-04")).get("subtotal"));   // 100 + 129 for seats + 2 of 7 workers at 29
    }

    // ── Two months, day by day ───────────────────────────────────────────────────

    @Test @DisplayName("Two months with a fixed clock: run, add a module, remove one, move down, invoice, fall overdue, be suspended, pay and come back")
    void twoMonths() {
        onTier("GROWTH");
        has("fleet", "hr", "accounting");
        tried("fuel");
        run.scheduled();
        UUID feb = invoice("2027-02");
        assertEquals(d("3020.07"), total(feb));

        clock.to("2027-02-02T10:00");
        invoices.send(feb, ann);
        assertEquals("2027-03-04", text("SELECT due_date::text FROM billing_invoices WHERE tenant_id = ?"));

        clock.to("2027-02-15T09:00");   // 14 of 28 days left; four modules, 5%
        ChangeService.Result added = change(of(Kind.ADD_MODULE, "fuel", null, null));
        jdbc.update("UPDATE tenant_modules SET activated_at = ? WHERE tenant_id = ? AND module_key = 'fuel'", Timestamp.from(clock.now), id);   // the entity uses the computer's clock
        assertEquals("NOW", added.effective());
        assertEquals("165.77", added.chargeNow().exVat());
        assertEquals("190.64", added.chargeNow().incVat());
        assertEquals("14 of 28 days", added.chargeNow().reason());
        assertEquals("2957.70", added.next().exVat());
        assertEquals(1, count("kind = 'CHANGE' AND status = 'DRAFT' AND total = 190.64"));

        clock.to("2027-02-20T09:00");
        ChangeService.Result removed = change(of(Kind.REMOVE_MODULE, "hr", null, null), of(Kind.CHANGE_PLAN, null, null, "STARTER"));
        assertEquals("LATER", removed.effective());
        assertEquals("0.00", removed.chargeNow().incVat());
        assertEquals("1184.65", removed.next().exVat());
        assertEquals("2027-03-01", removed.changes().get(0).effectiveOn());
        assertEquals("GROWTH", text("SELECT usage_tier FROM tenants WHERE id = ?"));
        assertEquals("1362.35", overview.of(id).next().total().incVat());

        clock.to("2027-03-01T00:05");
        changes.scheduled();
        assertEquals("STARTER", text("SELECT usage_tier FROM tenants WHERE id = ?"));
        clock.to("2027-03-01T06:00");
        run.scheduled();
        UUID mar = invoice("2027-03");
        assertEquals(d("1184.65"), invoices.get(mar).get("subtotal"));
        assertEquals(d("1362.35"), total(mar));   // the days in February were charged on the change invoice and are not charged again
        invoices.send(mar, ann);
        clock.to("2027-03-02T06:00");
        run.scheduled();
        assertEquals(3, count("TRUE"));

        clock.to("2027-03-04T02:15");
        assertEquals(0, overdue(true).run().moved());   // the last day to pay
        clock.to("2027-03-05T02:15");
        overdue(false).run();
        assertEquals("ACTIVE", status());   // report only
        assertEquals(1, overdue(true).run().moved());
        assertEquals("PAST_DUE", status());
        assertEquals("FULL", overview.of(id).overdue().access());
        assertEquals("2027-03-04T22:00:00Z", overview.of(id).overdue().since().toString());

        jdbc.update("UPDATE subscriptions SET updated_at = NOW() + interval '1 year' WHERE tenant_id = ?", id);   // an edit does not move the clock (M8)
        clock.to("2027-03-11T02:30");
        subscriptions.suspendGraceExpired();
        assertEquals("PAST_DUE", status());
        clock.to("2027-03-12T02:30");
        subscriptions.suspendGraceExpired();
        assertEquals("SUSPENDED", status());
        assertEquals("READ_ONLY", overview.of(id).overdue().access());

        clock.to("2027-03-13T12:00");
        invoices.pay(feb, d("1000"), "EFT", "part", null, "k1", ann);
        invoices.pay(feb, d("1000"), "EFT", "part", null, "k1", ann);   // the same payment twice
        assertEquals("SUSPENDED", status());
        assertEquals(d("2020.07"), invoices.get(feb).get("balance"));
        invoices.markPaid(feb, ann);
        assertEquals("ACTIVE", status());
        assertNull(overview.of(id).overdue());
        assertEquals("1362.35", overview.of(id).balance());
        assertEquals(List.of("SUSPENDED", "RESTORED"), jdbc.queryForList("SELECT kind FROM subscription_events WHERE tenant_id = ? AND kind IN ('SUSPENDED', 'RESTORED') ORDER BY kind DESC", String.class, id));
    }

    // ── Changes ──────────────────────────────────────────────────────────────────

    @Test @DisplayName("The Billing tab example: R1,500 a month, a R350 module with 12 of 31 days left")
    void billingTabExample() {
        jdbc.update("INSERT INTO module_catalogue (id, key, name, monthly_price) SELECT gen_random_uuid(), k, k, p FROM (VALUES ('zz-big', 1500), ('zz-small', 350)) v(k, p) WHERE NOT EXISTS (SELECT 1 FROM module_catalogue c WHERE c.key = v.k)");
        has("zz-big");
        tried("zz-small");
        clock.to("2027-03-01T06:00");
        run.run(MAR);
        clock.to("2027-03-20T15:00");
        ChangeService.Result r = changes.preview(id, List.of(of(Kind.ADD_MODULE, "zz-small", null, null)), user);
        assertEquals(List.of("1500.00", "225.00", "1725.00"), List.of(r.current().exVat(), r.current().vat(), r.current().incVat()));
        assertEquals(List.of("1850.00", "277.50", "2127.50"), List.of(r.next().exVat(), r.next().vat(), r.next().incVat()));
        assertEquals(List.of("135.48", "20.32", "155.80", "12 of 31 days"), List.of(r.chargeNow().exVat(), r.chargeNow().vat(), r.chargeNow().incVat(), r.chargeNow().reason()));
        assertEquals("CANCELLED", text("SELECT status FROM tenant_modules WHERE module_key = 'zz-small' AND tenant_id = ?"));   // looking changes nothing
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM billing_unbilled_periods WHERE tenant_id = ?", Integer.class, id));

        ChangeService.Result done = changes.confirm(id, r.quoteId(), user);
        assertEquals(r.chargeNow(), done.chargeNow());
        assertEquals(done.invoiceNumber(), changes.confirm(id, r.quoteId(), user).invoiceNumber());   // pressed twice
        assertEquals(1, count("kind = 'CHANGE' AND total = 155.80"));
    }

    @Test @DisplayName("Taking a free core app costs nothing, although it has a catalogue price")
    void freeCore() {
        tried("invoicing");
        ChangeService.Result r = change(of(Kind.ADD_MODULE, "invoicing", null, null));
        assertEquals("0.00", r.chargeNow().incVat());
        assertEquals("0.00", r.next().incVat());
        assertEquals(1, run.run(FEB).nothingToCharge());
    }

    @Test @DisplayName("Cancelled and taken back in the same month: the month is not charged twice")
    void backInTheSameMonth() {
        has("fleet");
        run.run(FEB);
        clock.to("2027-02-10T09:00");
        change(of(Kind.REMOVE_MODULE, "fleet", null, null));
        assertEquals("CHANGE_ALREADY_SCHEDULED", code(() -> change(of(Kind.ADD_MODULE, "fleet", null, null))));
        UUID change = (UUID) changes.waiting(id).get(0).get("id");
        UUID other = UUID.randomUUID();
        company(other, "o" + other.toString().substring(0, 8));
        assertEquals("NOT_FOUND", code(() -> changes.undo(other, change, user)));
        changes.undo(id, change, user);
        assertEquals("ACTIVE", text("SELECT status FROM tenant_modules WHERE tenant_id = ?"));
        assertEquals("299.00", overview.of(id).next().total().exVat());
        assertEquals("CHANGE_ALREADY_STARTED", code(() -> changes.undo(id, change, user)));
        assertEquals(1, count("TRUE"));
    }

    @Test @DisplayName("An upgrade is charged by the day at once; a downgrade waits, can be undone, and is never refunded")
    void planUpAndDown() {
        onTier("GROWTH");
        run.run(FEB);
        clock.to("2027-02-15T09:00");
        ChangeService.Result up = change(of(Kind.CHANGE_PLAN, null, null, "BUSINESS"));
        assertEquals("850.00", up.chargeNow().exVat());   // (2999 - 1299) x 14/28
        assertEquals("BUSINESS", text("SELECT usage_tier FROM tenants WHERE id = ?"));
        assertEquals(50, up.impact().get(0).limit());
        clock.to("2027-02-16T09:00");
        ChangeService.Result down = change(of(Kind.CHANGE_PLAN, null, null, "GROWTH"));
        assertEquals("LATER", down.effective());
        assertEquals("0.00", down.chargeNow().exVat());
        assertEquals("1299.00", down.next().exVat());
        changes.undo(id, down.changes().get(0).id(), user);
        assertEquals("2999.00", overview.of(id).next().total().exVat());
        clock.to("2027-03-01T06:00");
        run.run(MAR);
        assertEquals(d("2999.00"), invoices.get(invoice("2027-03")).get("subtotal"));
    }

    @Test @DisplayName("Going yearly starts when the month ends and charges the year once")
    void yearly() {
        onTier("GROWTH");
        run.run(FEB);
        clock.to("2027-02-10T09:00");
        ChangeService.Result r = change(new Request(Kind.CHANGE_PERIOD, null, null, null, "ANNUAL", null));
        assertEquals("LATER", r.effective());
        assertEquals("12990.00", r.next().exVat());
        clock.to("2027-03-01T06:00");
        changes.applyDue();
        run.run(MAR);
        assertEquals(d("12990.00"), invoices.get(invoice("2027-03")).get("subtotal"));
        clock.to("2027-04-01T06:00");
        assertEquals(1, run.run(YearMonth.of(2027, 4)).nothingToCharge());
    }

    @Test @DisplayName("Only an approved price that is in effect is used, the latest one; the agreed price then stays when the book changes")
    void thePriceBook() {
        has("warehousing");
        String price = "INSERT INTO module_tier_prices (module_key, tier_code, billing_period, amount, effective_from, approved, approved_by, approved_at) VALUES ('warehousing', 'SME', 'MONTHLY', ?, ?::date, ?, ?, ?)";
        jdbc.update("DELETE FROM tenant_module_subscriptions WHERE module_key = 'warehousing'");
        jdbc.update("DELETE FROM module_tier_prices WHERE module_key = 'warehousing' AND tier_code = 'SME'");
        jdbc.update(price, d("900"), "2027-01-01", false, null, null);
        assertEquals("TIER_NOT_ON_SALE", code(() -> change(of(Kind.CHANGE_TIER, "warehousing", "SME", null))));
        Timestamp now = Timestamp.from(clock.now);
        jdbc.update(price, d("800"), "2026-12-01", true, ann.id(), now);
        jdbc.update(price, d("850"), "2027-01-15", true, ann.id(), now);
        jdbc.update(price, d("999"), "2027-03-01", true, ann.id(), now);
        assertEquals("850.00", change(of(Kind.CHANGE_TIER, "warehousing", "SME", null)).next().exVat());
        engine.monthly(id, MAR, ann);
        assertEquals(d("850.00"), invoices.get(invoice("2027-03")).get("subtotal"));
    }

    @Test @DisplayName("Refused: a tier that is not on sale, an old quote, a price that moved, another company's quote and invoice")
    void refusals() {
        onTier("GROWTH");
        has("fleet");
        assertEquals("TIER_NOT_ON_SALE", code(() -> change(of(Kind.CHANGE_PLAN, null, null, "ENTERPRISE"))));
        ChangeService.Result q = changes.preview(id, List.of(of(Kind.CHANGE_PLAN, null, null, "BUSINESS")), user);
        UUID other = UUID.randomUUID();
        company(other, "o" + other.toString().substring(0, 8));
        assertEquals("NOT_FOUND", code(() -> changes.confirm(other, q.quoteId(), user)));
        jdbc.update("UPDATE tenant_modules SET status = 'CANCELLED' WHERE tenant_id = ?", id);
        assertEquals("QUOTE_CHANGED", code(() -> changes.confirm(id, q.quoteId(), user)));
        assertEquals("GROWTH", text("SELECT usage_tier FROM tenants WHERE id = ?"));
        clock.to("2027-02-01T06:31");
        assertEquals("QUOTE_EXPIRED", code(() -> changes.confirm(id, q.quoteId(), user)));
        engine.monthly(id, FEB, ann);
        invoices.send(invoice("2027-02"), ann);
        assertTrue(invoices.pdfForCompany(id, invoice("2027-02")).length > 0);
        assertEquals("NOT_FOUND", code(() -> invoices.pdfForCompany(other, invoice("2027-02"))));
        jdbc.update("UPDATE subscriptions SET status = 'SUSPENDED' WHERE tenant_id = ?", id);
        assertEquals("ACCOUNT_NOT_OPEN", code(() -> change(of(Kind.CHANGE_PLAN, null, null, "BUSINESS"))));
    }

    @Test @DisplayName("During the trial a change costs nothing now, and the overview shows what the company would pay afterwards")
    void duringTheTrial() {
        jdbc.update("UPDATE subscriptions SET status = 'PILOT', pilot_ends_at = TIMESTAMP '2027-02-20 08:00' WHERE tenant_id = ?", id);
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at) VALUES (?, 'fleet', 'TRIAL', TIMESTAMP '2027-02-20 08:00')", id);
        ChangeService.Result r = change(of(Kind.CHANGE_PLAN, null, null, "GROWTH"));
        assertEquals("0.00", r.chargeNow().incVat());
        BillingOverview.View v = overview.of(id);
        assertTrue(v.next().afterTrial());
        assertEquals("1598.00", v.next().total().exVat());   // 1299 + 299
        assertEquals(0, count("TRUE"));
    }

    // ── Void, credit, overdue ────────────────────────────────────────────────────

    @Test @DisplayName("What a voided invoice had charged is owed again and goes onto the next one")
    void voidGivesBack() {
        onTier("GROWTH");
        run.run(FEB);
        clock.to("2027-02-15T09:00");
        change(of(Kind.CHANGE_PLAN, null, null, "BUSINESS"));
        UUID change = jdbc.queryForObject("SELECT id FROM billing_invoices WHERE tenant_id = ? AND kind = 'CHANGE'", UUID.class, id);
        invoices.voidInvoice(change, ann);
        clock.to("2027-03-01T06:00");
        run.run(MAR);
        assertEquals(d("3849.00"), invoices.get(invoice("2027-03")).get("subtotal"));   // 2999 + 850
        invoices.voidInvoice(invoice("2027-03"), ann);
        assertEquals(1, run.run(MAR).made());   // voided, so the month can be made again
        assertEquals(d("3849.00"), invoices.get(invoice("2027-03")).get("subtotal"));
    }

    @Test @DisplayName("A credit note needs a second person, cannot exceed the balance, and settles the account")
    void creditNotes() {
        onTier("GROWTH");
        run.run(FEB);
        UUID inv = invoice("2027-02");
        assertEquals("INVOICE_NOT_SENT", code(() -> invoices.requestCredit(inv, null, "Charged by mistake", ann)));
        invoices.send(inv, ann);
        assertEquals("AMOUNT_TOO_HIGH", code(() -> invoices.requestCredit(inv, d("1300"), "Charged by mistake", ann)));
        UUID part = invoices.requestCredit(inv, d("299"), "Charged by mistake", ann);
        assertEquals("SEGREGATION_OF_DUTIES", code(() -> invoices.decideCredit(part, true, ann)));
        invoices.decideCredit(part, true, ben);
        assertEquals(d("1150.00"), invoices.get(inv).get("balance"));
        clock.to("2027-03-10T02:15");
        assertEquals(1, overdue(true).run().moved());
        invoices.decideCredit(invoices.requestCredit(inv, null, "The rest as well", ann), true, ben);
        assertEquals("CREDITED", invoices.get(inv).get("status"));
        assertEquals("ACTIVE", status());
    }

    @Test @DisplayName("An invoice from before the new billing is reported and never starts the process; a company that staff suspended stays suspended")
    void oldInvoicesAndStaffSuspension() {
        onTier("GROWTH");
        run.run(FEB);
        UUID inv = invoice("2027-02");
        invoices.send(inv, ann);
        jdbc.update("UPDATE billing_invoices SET imported = TRUE WHERE id = ?", inv);
        clock.to("2027-06-01T02:15");
        Overdue.Report r = overdue(true).run();
        assertEquals(0, r.moved());
        assertTrue(r.lines().stream().anyMatch(l -> l.contains(slug) && l.contains("before the new billing")));
        jdbc.update("UPDATE billing_invoices SET imported = FALSE WHERE id = ?", inv);
        assertEquals(1, overdue(true).run().moved());
        jdbc.update("UPDATE subscriptions SET status = 'SUSPENDED' WHERE tenant_id = ?", id);
        jdbc.update("UPDATE tenants SET status = 'SUSPENDED' WHERE id = ?", id);
        invoices.markPaid(inv, ann);
        assertEquals("SUSPENDED", status());
    }

    @Test @DisplayName("With one invoice paid and another overdue, the days count from the one that is left")
    void theClockMovesToTheOldestUnpaid() {
        onTier("GROWTH");
        run.run(FEB);
        invoices.send(invoice("2027-02"), ann);
        clock.to("2027-03-01T06:00");
        run.run(MAR);
        invoices.send(invoice("2027-03"), ann);
        clock.to("2027-04-02T02:15");
        overdue(true).run();
        assertEquals("2027-03-03T22:00:00Z", overview.of(id).overdue().since().toString());
        invoices.markPaid(invoice("2027-02"), ann);
        assertEquals("PAST_DUE", status());
        assertEquals("2027-03-31T22:00:00Z", overview.of(id).overdue().since().toString());
    }

    @Test @DisplayName("Monthly revenue is what the invoices charge: discounts taken off, a yearly price as a twelfth, one-off lines left out")
    void monthlyRevenue() {
        jdbc.update("INSERT INTO billing_invoices (id, invoice_number, tenant_id, tenant_name, tenant_email, kind, period_start, period_label, subtotal, vat_rate, vat_amount, total, due_date) VALUES (?, ?, ?, 'Z', 'z', 'MONTHLY', DATE '2020-01-01', 'x', 0, 0.15, 0, 0, CURRENT_DATE)", id, slug, id);
        String line = "INSERT INTO billing_invoice_lines (invoice_id, line_no, kind, module_key, description, unit_price, gross, discount_amount, discount_source, net, billed_every, period_from, period_to) VALUES (?, ?, 'MODULE', 'fleet', 'x', 0, ?, ?, 'CODE:X', ?, ?, CURRENT_DATE - 5, CURRENT_DATE + 5)";
        jdbc.update(line, id, 1, d("299"), d("29.90"), d("269.10"), "MONTH");
        jdbc.update(line, id, 2, d("1200"), d("0"), d("1200"), "YEAR");
        jdbc.update(line, id, 3, d("500"), d("0"), d("500"), "ONCE");
        assertEquals("369.10", text("SELECT SUM(net)::text FROM billing_monthly_revenue WHERE tenant_id = ?"));
        jdbc.update("UPDATE billing_invoices SET status = 'VOID' WHERE id = ?", id);
        assertNull(text("SELECT SUM(net)::text FROM billing_monthly_revenue WHERE tenant_id = ?"));
    }
}
