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
        assertTrue(v.modules().size() >= 44);   // 46 rows, the two insurance modules are not sold
        for (SubscriptionCatalogue.Module m : v.modules()) {
            if (m.summary() == null) continue;   // made by another test
            assertFalse(m.shortName().isBlank() || m.icon().isBlank() || m.summary().isBlank() || m.description().isBlank(), m.key());
            assertTrue(m.icon().matches("[A-Z][A-Za-z0-9]+"), m.key() + " " + m.icon());
        }
        assertEquals("299.00", module("fleet").price().exVat());
        assertEquals("44.85", module("fleet").price().vat());
        assertEquals("343.85", module("fleet").price().incVat());
        assertNull(module("accountant").price(), "no price is decided, which is not the same as free");
        assertNull(module("invoicing").price());
        assertEquals("CORE", module("crm").kind());
        assertEquals("SERVICE", module("ap").kind());
        assertTrue(module("debtcollection").needs().stream().anyMatch(l -> l.key().equals("invoicing")));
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
