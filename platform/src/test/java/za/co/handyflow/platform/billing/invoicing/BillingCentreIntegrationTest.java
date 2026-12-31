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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.billing.application.internal.ModuleImpact;
import za.co.handyflow.platform.billing.application.internal.ModuleService;
import za.co.handyflow.platform.billing.dto.CancelPreviewResponse;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Kind;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Request;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.billing.invoicing.Marketplace.State;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.identity.TenantBillingDetails;
import za.co.handyflow.platform.shared.ModuleRecords;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** What the Billing and Marketplace screens read, against a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class BillingCentreIntegrationTest {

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
    @Autowired TestClock clock;
    @Autowired ChangeService changes;
    @Autowired SubscriptionInvoices invoices;
    @Autowired SubscriptionCatalogue catalogue;
    @Autowired Marketplace marketplace;
    @Autowired BillingRecords records;
    @Autowired ModuleService modules;
    @Autowired ModuleImpact impact;
    @Autowired TenantBillingDetails details;
    @Autowired za.co.handyflow.platform.admin.application.internal.PriceProposals prices;

    final UUID id = UUID.randomUUID(), other = UUID.randomUUID(), user = UUID.randomUUID();
    Actor ann, ben;

    @BeforeEach void aPayingCompany() {
        clock.to("2027-02-10T09:00");
        ann = person("ann", "SUPERADMIN");
        ben = person("ben", "FINANCE");
        jdbc.update("UPDATE module_tier_prices SET approved = TRUE, approved_by = ?, approved_at = NOW() WHERE module_key LIKE 'platform%' AND NOT approved", ann.id());
        jdbc.update("UPDATE module_catalogue SET min_platform_tier = NULL");
        company(id, "c" + id.toString().substring(0, 8));
        company(other, "c" + other.toString().substring(0, 8));
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, status) VALUES (?, ?, ?, '!', 'Thandi', 'Mokoena', 'ACTIVE')", user, id, user + "@example.com");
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

    private ChangeService.Result change(Kind k, String module) { return changes.confirm(id, changes.preview(id, List.of(new Request(k, module, null, null, null, null)), user).quoteId(), user); }

    private Marketplace.Entry entry(String key) { return marketplace.of(id).modules().stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow(); }

    private SubscriptionCatalogue.Module module(String key) { return catalogue.view().modules().stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow(); }

    private void aBoard(UUID tenant) {
        jdbc.update("INSERT INTO task_boards (tenant_id, name) VALUES (?, 'Board')", tenant);
    }

    @Test @DisplayName("Every catalogue row has a name for menus, an icon, a line of use and a description; prices come with and without VAT")
    void theCatalogueIsComplete() {
        SubscriptionCatalogue.View v = catalogue.view();
        assertTrue(v.modules().size() >= 34);   // 46 rows; the two insurance modules and the ten without a price are not offered (V1545)
        for (SubscriptionCatalogue.Module m : v.modules()) {
            if (m.summary() == null) continue;   // made by another test
            assertFalse(m.shortName().isBlank() || m.icon().isBlank() || m.summary().isBlank() || m.description().isBlank(), m.key());
            assertTrue(m.icon().matches("[A-Z][A-Za-z0-9]+"), m.key() + " " + m.icon());
        }
        assertEquals("299.00", module("fleet").price().exVat());
        assertEquals("44.85", module("fleet").price().vat());
        assertEquals("343.85", module("fleet").price().incVat());
        assertNull(module("invoicing").price());
        assertEquals("CORE", module("crm").kind());
        assertEquals("SERVICE", module("ap").kind());
        assertTrue(catalogue.notOffered(List.of("debtcollection")).get(0).needs().stream().anyMatch(l -> l.key().equals("invoicing")));
        assertTrue(module("fuel").worksWith().stream().anyMatch(l -> l.key().equals("fleet")));
        assertTrue(module("contracting").worksWith().stream().anyMatch(l -> l.key().equals("earthmoving")), "true both ways");
        SubscriptionCatalogue.Plan growth = v.plans().stream().filter(p -> p.code().equals("GROWTH")).findFirst().orElseThrow();
        assertEquals("1493.85", growth.monthly().incVat());
        assertEquals("12990.00", growth.annual().exVat());
        assertEquals(20, growth.limits().get("SEATS"));
        assertEquals("67.85", growth.seat().incVat());
    }

    @Test @DisplayName("A tier without an approved price is shown without one")
    void unapprovedPricesStayHidden() {
        assertTrue(module("bookkeeping").tiers().size() == 4 && module("bookkeeping").tiers().stream().allMatch(t -> t.monthly() == null));
        assertNull(catalogue.view().plans().stream().filter(p -> p.code().equals("ENTERPRISE")).findFirst().orElseThrow().monthly());
    }

    @Test @DisplayName("The states of the marketplace")
    void states() {
        has("tasks", "fuel");
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at, trial_ends_at) VALUES (?, 'fleet', 'TRIAL', TIMESTAMP '2027-02-01 08:00', TIMESTAMP '2027-03-03 08:00')", id);
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at, legacy_access) VALUES (?, 'events', 'LEGACY', TIMESTAMP '2026-02-01 08:00', TRUE)", id);
        tried("clinic");
        aBoard(id);
        assertEquals(State.SUBSCRIBED, entry("tasks").state());
        assertEquals("162.78", entry("tasks").price().incVat(), "149.00 less the volume discount for three modules, plus VAT");
        assertEquals("2027-03-01", entry("tasks").renewsOn());
        assertNull(entry("fleet").renewsOn());
        assertEquals(State.SETUP, entry("fuel").state(), "it has the module and entered nothing yet");
        assertTrue(entry("fuel").open());
        assertEquals(State.SETUP, entry("fleet").state());
        assertEquals("284.05", entry("fleet").price().exVat(), "what it costs after the trial, with the same discount");
        assertNotNull(entry("fleet").trialEndsAt());
        assertFalse(entry("events").charged());
        assertNull(entry("events").price());
        assertEquals(State.CANCELLED, entry("clinic").state());
        assertFalse(entry("clinic").open());
        assertTrue(entry("clinic").trialUsed());
        assertEquals(State.AVAILABLE, entry("hr").state());
        assertFalse(entry("hr").trialUsed());
        assertEquals(State.INCLUDED, entry("crm").state());
        assertTrue(marketplace.of(id).modules().stream().noneMatch(m -> m.key().startsWith("insurance")), "not sold and not held");
    }

    @Test @DisplayName("A module that needs a higher plan says so and is refused; nothing needs one until someone sets it")
    void higherTier() {
        onTier("STARTER");
        assertTrue(marketplace.of(id).modules().stream().noneMatch(m -> m.state() == State.HIGHER_TIER));
        jdbc.update("UPDATE module_catalogue SET min_platform_tier = 'GROWTH' WHERE key = 'hr'");
        assertEquals(State.HIGHER_TIER, entry("hr").state());
        assertEquals("TIER_REQUIRED", assertThrows(HandyFlowException.class, () -> change(Kind.ADD_MODULE, "hr")).getErrorCode());
        onTierNow("GROWTH");
        assertEquals(State.AVAILABLE, entry("hr").state());
        assertDoesNotThrow(() -> change(Kind.ADD_MODULE, "hr"));
    }

    private void onTierNow(String tier) { jdbc.update("UPDATE tenants SET usage_tier = ? WHERE id = ?", tier, id); }

    @Test @DisplayName("At most three suggestions, only for something not held, each with a module that is held")
    void suggestions() {
        has("fuel");
        List<Marketplace.Suggestion> s = marketplace.of(id).suggestions();
        assertEquals(3, s.size());
        assertEquals(new Marketplace.Suggestion("fleet", "fuel", "Fleet adds trips, services and running costs for each vehicle."), s.get(0));
        assertTrue(s.stream().noneMatch(x -> x.key().equals("fuel")));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tenant_modules WHERE tenant_id = ? AND module_key = 'fleet'", Integer.class, id));
    }

    // ── Modules that are not offered (V1545) ─────────────────────────────────────

    static final List<String> HIDDEN = List.of("accountant", "auditpractice", "bookingagency", "collectionsagency", "debtcollection", "externalaudit", "internal-audit", "legalcompliance", "payrollbureau", "recruitmentagency");

    private String status(String key) { return jdbc.queryForObject("SELECT status FROM tenant_modules WHERE tenant_id = ? AND module_key = ?", String.class, id, key); }

    @Test @DisplayName("Build check: a sold module that is offered has a price, or is on the list of agreed free modules with its reason")
    void nothingIsOfferedAtR0ByAccident() {
        assertEquals(List.of(), jdbc.queryForList("SELECT key FROM module_catalogue WHERE kind = 'SOLD' AND active AND is_active AND monthly_price <= 0 AND free_reason IS NULL", String.class));
        for (String k : HIDDEN) assertThrows(org.springframework.dao.DataAccessException.class, () -> jdbc.update("UPDATE module_catalogue SET is_active = TRUE WHERE key = ?", k), k);
        assertThrows(org.springframework.dao.DataAccessException.class, () -> jdbc.update("UPDATE module_catalogue SET monthly_price = 0 WHERE key = 'fleet'"));
    }

    @Test @DisplayName("Staff cannot price an offered module at R0; an approved price of a hidden module does not offer it by itself")
    void staffCannotMakeR0() {
        assertEquals("PRICE_REQUIRED", assertThrows(HandyFlowException.class, () -> prices.propose(ann.id(), ann.email(), "fleet", java.math.BigDecimal.ZERO, null)).getErrorCode());
        UUID p = prices.propose(ann.id(), ann.email(), "accountant", new java.math.BigDecimal("499"), null);
        prices.approve(ben.id(), ben.email(), p);
        try {
            assertTrue(catalogue.view().modules().stream().noneMatch(m -> m.key().equals("accountant")));
        } finally {
            jdbc.update("UPDATE module_catalogue SET monthly_price = 0 WHERE key = 'accountant'");
        }
    }

    @Test @DisplayName("New company: a hidden module is not in the price list, not suggested, and is refused when somebody asks for it directly")
    void newCompanyCannotGetAHiddenModule() {
        for (String k : HIDDEN) {
            assertTrue(catalogue.view().modules().stream().noneMatch(m -> m.key().equals(k)), k);
            assertTrue(modules.getCatalogue().stream().noneMatch(m -> m.key().equals(k)), k);
            assertTrue(marketplace.of(id).modules().stream().noneMatch(m -> m.key().equals(k)), k);
            assertEquals("MODULE_NOT_OFFERED", assertThrows(HandyFlowException.class, () -> change(Kind.ADD_MODULE, k)).getErrorCode(), k);
            assertEquals("MODULE_NOT_OFFERED", assertThrows(HandyFlowException.class, () -> modules.activateModule(TenantId.of(id), k, null, user)).getErrorCode(), k);
        }
        modules.activateModules(TenantId.of(id), HIDDEN, user);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tenant_modules WHERE tenant_id = ?", Integer.class, id));
        assertEquals(List.of(), marketplace.of(id).notOffered());
    }

    @Test @DisplayName("Existing company: it keeps the module, sees its name, can remove it, take that back, and cannot add it again once it is gone")
    void existingCompanyKeepsAHiddenModule() {
        has("fuel", "auditpractice");
        Marketplace.Entry e = entry("auditpractice");
        assertTrue(e.open() && !e.offered() && e.state() != State.CANCELLED);
        assertEquals("Audit Firm", marketplace.of(id).notOffered().get(0).shortName());
        assertTrue(entry("fuel").offered());
        assertEquals("ACTIVE", modules.activateModule(TenantId.of(id), "auditpractice", null, user).status(), "asking again for what it has changes nothing");

        ChangeService.Result r = change(Kind.REMOVE_MODULE, "auditpractice");
        assertEquals("CANCELLED", status("auditpractice"));
        assertTrue(entry("auditpractice").open(), "until the end of the month");
        changes.undo(id, UUID.fromString(r.changes().get(0).id().toString()), user);
        assertEquals("ACTIVE", status("auditpractice"));

        change(Kind.REMOVE_MODULE, "auditpractice");
        clock.to("2027-03-02T09:00");
        changes.applyDue();
        assertEquals("MODULE_NOT_OFFERED", assertThrows(HandyFlowException.class, () -> change(Kind.ADD_MODULE, "auditpractice")).getErrorCode());
        assertEquals("CANCELLED", status("auditpractice"));
    }

    @Test @DisplayName("Existing company: hiding a module does not change what it pays")
    void hidingChangesNoInvoice() {
        has("fuel", "auditpractice");
        assertEquals(List.of("fuel"), marketplace.of(id).modules().stream().filter(m -> m.price() != null).map(Marketplace.Entry::key).toList());
        assertEquals("349.00", entry("fuel").price().exVat());
    }

    @Test @DisplayName("A trial of a hidden module runs to the date it was given")
    void aRunningTrialStays() {
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at, trial_ends_at) VALUES (?, 'bookingagency', 'TRIAL', now(), now() + interval '20 days')", id);
        Timestamp until = jdbc.queryForObject("SELECT trial_ends_at FROM tenant_modules WHERE tenant_id = ? AND module_key = 'bookingagency'", Timestamp.class, id);
        assertTrue(modules.activateModule(TenantId.of(id), "bookingagency", null, user).accessible());
        assertEquals("TRIAL", status("bookingagency"));
        assertEquals(until, jdbc.queryForObject("SELECT trial_ends_at FROM tenant_modules WHERE tenant_id = ? AND module_key = 'bookingagency'", Timestamp.class, id));
    }

    @Test @DisplayName("Free on purpose: it is offered as free, can be added and is never charged")
    void freeOnPurpose() {
        jdbc.update("UPDATE module_catalogue SET free_reason = 'Test: agreed by the owner', is_active = TRUE WHERE key = 'legalcompliance'");
        try {
            assertTrue(module("legalcompliance").free());
            assertNull(module("legalcompliance").price());
            assertFalse(module("fleet").free());
            assertTrue(modules.getCatalogue().stream().filter(m -> m.key().equals("legalcompliance")).findFirst().orElseThrow().free());
            tried("legalcompliance");
            assertEquals("0.00", change(Kind.ADD_MODULE, "legalcompliance").chargeNow().exVat());
            assertEquals("ACTIVE", status("legalcompliance"));
        } finally {
            jdbc.update("UPDATE module_catalogue SET free_reason = NULL, is_active = FALSE WHERE key = 'legalcompliance'");
        }
    }

    @Test @DisplayName("The pilot prices are proposals: recorded with their units, not approved, and no customer can choose one")
    void pilotPricesAreNotOnSale() {
        assertEquals(40, jdbc.queryForObject("SELECT count(*) FROM module_tier_prices WHERE note LIKE 'V1545%'", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM module_tier_prices WHERE note LIKE 'V1545%' AND approved", Integer.class));
        has("accountant");
        assertTrue(marketplace.of(id).notOffered().get(0).tiers().stream().allMatch(t -> t.monthly() == null));
        assertEquals("TIER_NOT_ON_SALE", assertThrows(HandyFlowException.class, () -> changes.preview(id, List.of(new Request(Kind.CHANGE_TIER, "accountant", "GROWTH", null, null, null)), user)).getErrorCode());
        // Moving up must become cheaper before the next tier's included number is reached.
        assertEquals(List.of(), jdbc.queryForList("""
            SELECT a.module_key || ' ' || a.tier_code FROM module_tier_prices a JOIN module_tiers ta ON ta.module_key = a.module_key AND ta.tier_code = a.tier_code
              JOIN LATERAL (SELECT b.amount, b.units_included FROM module_tier_prices b JOIN module_tiers tb ON tb.module_key = b.module_key AND tb.tier_code = b.tier_code
                             WHERE b.module_key = a.module_key AND b.note LIKE 'V1545%' AND tb.sort_order > ta.sort_order ORDER BY tb.sort_order LIMIT 1) n ON TRUE
             WHERE a.note LIKE 'V1545%' AND a.unit_amount IS NOT NULL AND n.amount IS NOT NULL AND a.amount + (n.units_included - a.units_included) * a.unit_amount <= n.amount
            """, String.class));
    }

    @Test @DisplayName("What is free cannot be added or paid for")
    void freeModulesCannotBeAdded() {
        for (String key : List.of("crm", "catalogue", "ap", "projects"))
            assertEquals("ALREADY_INCLUDED", assertThrows(HandyFlowException.class, () -> change(Kind.ADD_MODULE, key)).getErrorCode());
        modules.activateModules(TenantId.of(id), List.of("crm", "catalogue"), user);   // what the sign-up page sends
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tenant_modules WHERE tenant_id = ?", Integer.class, id));
    }

    @Test @DisplayName("Each of the 42 modules counts its own records, and the count is this company's only")
    void everyModuleCounts() {
        List<String> sold = jdbc.queryForList("SELECT key FROM module_catalogue WHERE summary IS NOT NULL AND (kind = 'SOLD' OR key = 'invoicing')", String.class);
        assertEquals(42, sold.size());
        for (String key : sold) {
            List<ModuleRecords.Count> counts = impact.records(id, key).orElseThrow(() -> new AssertionError(key + " could not be counted"));
            assertFalse(counts.isEmpty(), key);
            assertTrue(counts.stream().allMatch(c -> c.count() == 0), key);
            assertEquals(false, impact.started(id, key).orElseThrow(() -> new AssertionError(key)));
        }
        aBoard(id);
        aBoard(other);
        aBoard(other);
        assertEquals(1, impact.records(id, "tasks").orElseThrow().get(0).count());
        assertEquals(2, impact.records(other, "tasks").orElseThrow().get(0).count());
    }

    @Test @DisplayName("Not known is said as not known, never as nothing (M: cancel preview)")
    void unknownIsNotZero() {
        CancelPreviewResponse unknown = modules.getCancelPreview(TenantId.of(id), "no-such-module");
        assertNull(unknown.affectedRecords());
        assertTrue(unknown.message().startsWith("We could not count"));
        CancelPreviewResponse none = modules.getCancelPreview(TenantId.of(id), "tasks");
        assertEquals(0L, none.affectedRecords());
        assertEquals("Nothing has been entered in this module yet.", none.message());
        aBoard(id);
        assertEquals("1 record is kept and comes back when you add the module again.", modules.getCancelPreview(TenantId.of(id), "tasks").message());
    }

    @Test @DisplayName("A removal shows the people and the linked modules, keeps the data, and takes a reason afterwards")
    void removal() {
        has("tasks", "fuel", "fleet");
        aBoard(id);
        UUID role = UUID.randomUUID();
        jdbc.update("INSERT INTO roles (id, tenant_id, name) VALUES (?, ?, 'Driver')", role, id);
        jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE module_key = 'fuel'", role);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", user, role);
        CancelPreviewResponse p = modules.getCancelPreview(TenantId.of(id), "fuel");
        assertEquals(1, p.people());
        assertTrue(p.linked().stream().anyMatch(l -> l.key().equals("fleet") && !l.needsIt()));
        assertTrue(p.linked().stream().noneMatch(l -> l.key().equals("hr")), "the company does not have HR");
        assertEquals(1, entry("fuel").people());

        ChangeService.Result r = change(Kind.REMOVE_MODULE, "tasks");
        UUID change = r.changes().get(0).id();
        assertEquals("-109.15", r.difference().exVat(), "149.00 less, but the volume discount for three modules goes too");
        assertEquals("-16.37", r.difference().vat());
        assertEquals(State.CANCELLED, entry("tasks").state());
        assertTrue(entry("tasks").open(), "until the end of the month");
        assertEquals(change, entry("tasks").changeId());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM task_boards WHERE tenant_id = ?", Integer.class, id));
        records.removalReason(id, change, " Too expensive ", user);
        assertEquals("NOT_FOUND", assertThrows(HandyFlowException.class, () -> records.removalReason(other, change, "x", user)).getErrorCode());
        clock.to("2027-02-10T09:05");
        changes.undo(id, change, user);
        assertEquals(State.SUBSCRIBED, entry("tasks").state());

        BillingRecords.Page<BillingRecords.Event> h = records.history(id, 0, 25);
        assertEquals(List.of("CHANGE_UNDONE", "REMOVAL_REASON", "REMOVE_MODULE"), h.items().stream().map(BillingRecords.Event::kind).sorted().toList());
        BillingRecords.Event removed = h.items().stream().filter(e -> e.kind().equals("REMOVE_MODULE")).findFirst().orElseThrow();
        assertEquals("Thandi Mokoena", removed.who());
        assertEquals("-109.15", removed.monthlyChange());
        assertEquals("Too expensive", h.items().stream().filter(e -> e.kind().equals("REMOVAL_REASON")).findFirst().orElseThrow().reason());
        assertEquals(0, records.history(other, 0, 25).total());
        assertEquals(1, records.history(id, 1, 2).items().size());
        assertEquals(3, records.history(id, 1, 2).total());
    }

    @Test @DisplayName("Invoices, credit notes and payments are one list, for this company only; drafts are not in it")
    void documents() {
        tried("fuel");
        change(Kind.ADD_MODULE, "fuel");
        assertEquals(0, records.documents(id, 0, 25).total(), "a draft is not an invoice yet");
        UUID invoice = jdbc.queryForObject("SELECT id FROM billing_invoices WHERE tenant_id = ?", UUID.class, id);
        invoices.send(invoice, ann);
        details.update(id, " Lindiwe ", "accounts@zeta.co.za", "", "PO-77");
        UUID credit = UUID.randomUUID();
        jdbc.update("INSERT INTO billing_credit_notes (id, credit_number, invoice_id, tenant_id, subtotal, vat_amount, total, reason, status, requested_by, requested_at, decided_by, decided_at) VALUES (?, ?, ?, ?, 10, 1.5, 11.5, 'Agreed', 'APPROVED', ?, ?, ?, ?)",
                credit, "CN-" + credit.toString().substring(0, 8), invoice, id, ann.id(), Timestamp.from(clock.instant()), ben.id(), Timestamp.from(clock.instant().plusSeconds(60)));
        jdbc.update("INSERT INTO billing_payments (tenant_id, invoice_id, amount, method, reference, received_on) VALUES (?, ?, 100, 'EFT', 'REF1', DATE '2027-02-12')", id, invoice);
        BillingRecords.Page<BillingRecords.Document> d = records.documents(id, 0, 25);
        assertEquals(List.of("PAYMENT", "CREDIT_NOTE", "INVOICE"), d.items().stream().map(BillingRecords.Document::kind).toList());
        assertEquals("/api/v1/billing/invoices/" + invoice + "/pdf", d.items().get(2).pdf());
        assertEquals(d.items().get(2).number(), d.items().get(0).about());
        assertNull(d.items().get(0).pdf());
        assertEquals("CREDIT_NOTE", records.documents(id, 1, 1).items().get(0).kind());
        assertEquals(0, records.documents(other, 0, 25).total());
        assertTrue(invoices.creditNotePdfForCompany(id, credit).length > 0);
        assertEquals("NOT_FOUND", assertThrows(HandyFlowException.class, () -> invoices.creditNotePdfForCompany(other, credit)).getErrorCode());
    }

    @Test @DisplayName("The billing contact and order number can be changed, the VAT number cannot, and empty means empty")
    void billingDetails() {
        jdbc.update("UPDATE tenants SET vat_number = '4123456789' WHERE id = ?", id);
        TenantBillingDetails.Details d = details.update(id, " Lindiwe ", "accounts@zeta.co.za", " ", "PO-77");
        assertEquals("Lindiwe", d.contactName());
        assertNull(d.phone());
        assertEquals("PO-77", d.purchaseOrderNumber());
        assertEquals("4123456789", d.vatNumber());
        assertNull(details.get(other).purchaseOrderNumber());
    }
}
