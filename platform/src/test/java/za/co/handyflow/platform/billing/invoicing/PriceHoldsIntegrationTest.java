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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.admin.application.internal.PriceProposals;
import za.co.handyflow.platform.billing.application.internal.ModuleService;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Who keeps which price when a module becomes dearer, and that nobody pays more without a notice. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class PriceHoldsIntegrationTest {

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

    /** Keeps what was sent, and refuses an address when told to. */
    static class Post extends EmailService {
        final List<Outgoing> sent = new ArrayList<>();
        volatile String refuses;
        Post() { super(null); }
        @Override public void sendMessageNow(Outgoing o) throws Exception { if (o.to().equals(refuses)) throw new java.io.IOException("mailbox unavailable"); sent.add(o); }
    }

    @TestConfiguration
    static class Beans {
        @Bean @Primary TestClock testClock() { return new TestClock(); }
        @Bean @Primary Post post() { return new Post(); }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TestClock clock;
    @Autowired Post post;
    @Autowired PriceHolds holds;
    @Autowired PriceProposals prices;
    @Autowired ModuleService modules;
    @Autowired InvoiceEngine engine;
    @Autowired Marketplace marketplace;

    static final LocalDate MAY = LocalDate.parse("2027-05-01");
    final UUID zeta = UUID.randomUUID(), yolanda = UUID.randomUUID(), fresh = UUID.randomUUID();
    Actor ann, ben;

    @BeforeEach void twoCompaniesPayForFuel() {
        clock.to("2027-02-10T09:00");
        post.sent.clear(); post.refuses = null;
        jdbc.update("DELETE FROM module_price_holds");
        jdbc.update("DELETE FROM tenant_modules WHERE module_key = 'fuel'");
        jdbc.update("UPDATE module_catalogue SET monthly_price = 349 WHERE key = 'fuel'");
        ann = person("ann"); ben = person("ben");
        company(zeta, "Zeta"); company(yolanda, "Yolanda"); company(fresh, "Fresh");
        has(zeta, "ACTIVE"); has(yolanda, "ACTIVE");
    }

    @AfterEach void theListPriceAgain() { jdbc.update("DELETE FROM module_price_holds"); jdbc.update("UPDATE module_catalogue SET monthly_price = 349 WHERE key = 'fuel'"); jdbc.update("DELETE FROM module_price_holds"); }

    private Actor person(String name) {
        UUID p = UUID.randomUUID();
        jdbc.update("INSERT INTO admin_users (id, email, password_hash, full_name, role, active) VALUES (?, ?, '!', ?, 'SUPERADMIN', TRUE)", p, name + p + "@handyflow.co.za", name);
        return new Actor(p, name + p + "@handyflow.co.za");
    }

    private void company(UUID t, String name) {
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')", t, t, name, "h" + t, mail(t));
        jdbc.update("INSERT INTO subscriptions (tenant_id, plan_id, status, current_period_end) SELECT ?, id, 'ACTIVE', NOW() + interval '30 days' FROM plans WHERE name = 'ESSENTIAL'", t);
    }

    private static String mail(UUID t) { return t + "@example.com"; }

    private void has(UUID t, String status) { jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at) VALUES (?, 'fuel', ?, TIMESTAMP '2026-11-10 08:00')", t, status); }

    /** Two people, as always. */
    private void newPrice(String price) { prices.approve(ben.id(), ben.email(), prices.propose(ann.id(), ann.email(), "fuel", new BigDecimal(price), null)); }

    private String pays(UUID t, String day) { return jdbc.queryForObject("SELECT hf_module_price(?, 'fuel', ?)", BigDecimal.class, t, Date.valueOf(day)).toPlainString(); }

    private String invoiced(UUID t, String month) {
        UUID id = engine.monthly(t, YearMonth.parse(month), ann).id();
        return jdbc.queryForObject("SELECT unit_price FROM billing_invoice_lines WHERE invoice_id = ? AND module_key = 'fuel'", BigDecimal.class, id).toPlainString();
    }

    private Marketplace.Entry entry(UUID t) { return marketplace.of(t).modules().stream().filter(m -> m.key().equals("fuel")).findFirst().orElseThrow(); }

    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    @Test @DisplayName("A dearer price is for new customers; whoever pays already keeps the old one, on the invoice too, without an end")
    void existingCustomersKeepTheirPrice() {
        newPrice("399");
        assertEquals("349.00", invoiced(zeta, "2027-03"));
        assertEquals("349.00", invoiced(zeta, "2027-01"), "a late invoice for an earlier month as well");
        assertEquals("349.00", pays(zeta, "2030-01-01"));
        clock.to("2027-03-02T09:00");
        has(fresh, "ACTIVE");
        assertEquals("399.00", invoiced(fresh, "2027-04"));
        assertEquals("349.00", entry(zeta).price().exVat());
        assertNull(entry(zeta).nextPrice());
        assertEquals(List.of("Yolanda", "Zeta"), holds.list().get(0).companies().stream().map(PriceHolds.Company::name).toList());
        assertTrue(post.sent.isEmpty());
    }

    @Test @DisplayName("It does not matter how the price is raised: by hand in the database it is held as well")
    void byHandToo() {
        jdbc.update("UPDATE module_catalogue SET monthly_price = 500 WHERE key = 'fuel'");
        assertEquals("349.00", pays(zeta, "2027-06-01"));
    }

    @Test @DisplayName("A lower price is for everyone at once; when it rises again they keep the lower one")
    void lowerForEveryone() {
        newPrice("399");
        newPrice("299");
        assertEquals("299.00", pays(zeta, "2027-03-01"));
        assertTrue(holds.list().isEmpty(), "nobody keeps an old price that is dearer");
        newPrice("450");
        assertEquals("299.00", pays(zeta, "2027-03-01"));
    }

    @Test @DisplayName("The end needs the 1st of a month and 60 days; the notice names both prices with VAT, the day and the way out")
    void theNotice() {
        newPrice("399");
        PriceHolds.Notice n = holds.preview("fuel", null);
        assertEquals("2027-05-01", n.firstDate());
        assertEquals(2, n.companies());
        assertEquals("The price of Fuel changes on 1 May 2027", n.subject());
        for (String s : List.of("Yolanda", "R349.00 a month excl. VAT (R401.35 incl. VAT)", "R399.00 a month excl. VAT (R458.85 incl. VAT)", "1 May 2027", "remove it")) assertTrue(n.text().contains(s), s);
        refused("DATE_TOO_EARLY", () -> holds.end("fuel", LocalDate.parse("2027-04-01"), new BigDecimal("399"), ann));
        refused("DATE_NOT_FIRST", () -> holds.end("fuel", LocalDate.parse("2027-05-15"), new BigDecimal("399"), ann));
        refused("PRICE_CHANGED", () -> holds.end("fuel", MAY, new BigDecimal("398"), ann));
        refused("NOTHING_HELD", () -> holds.end("fleet", MAY, new BigDecimal("299"), ann));
        assertTrue(post.sent.isEmpty());
    }

    @Test @DisplayName("After the notice the old price runs to that day and the new one starts on it; the company sees it in its billing and history")
    void afterTheNotice() {
        newPrice("399");
        assertEquals(new PriceHolds.Outcome(2, List.of()), holds.end("fuel", MAY, new BigDecimal("399.00"), ann));
        assertEquals(2, post.sent.size());
        assertEquals("349.00", invoiced(zeta, "2027-04"));
        assertEquals("349.00", entry(zeta).price().exVat());
        assertEquals("399.00", entry(zeta).nextPrice().exVat());
        assertEquals("2027-05-01", entry(zeta).nextPriceFrom());
        clock.to("2027-05-01T07:00");
        assertEquals("399.00", invoiced(zeta, "2027-05"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM subscription_events WHERE tenant_id = ? AND kind = 'PRICE_CHANGE_ANNOUNCED'", Integer.class, zeta));
        assertEquals(mail(zeta), jdbc.queryForObject("SELECT notice_to FROM module_price_holds WHERE tenant_id = ?", String.class, zeta));
        assertTrue(holds.list().isEmpty());
    }

    @Test @DisplayName("Where the mail is refused nothing changes; trying again writes to that company only")
    void noNoticeNoEnd() {
        newPrice("399");
        post.refuses = mail(zeta);
        assertEquals(new PriceHolds.Outcome(1, List.of("Zeta")), holds.end("fuel", MAY, new BigDecimal("399"), ann));
        assertEquals("349.00", pays(zeta, "2027-06-01"));
        assertEquals("399.00", pays(yolanda, "2027-06-01"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM subscription_events WHERE tenant_id = ?", Integer.class, zeta));
        post.refuses = null; post.sent.clear();
        assertEquals(1, holds.end("fuel", MAY, new BigDecimal("399"), ann).told());
        assertEquals(List.of(mail(zeta)), post.sent.stream().map(EmailService.Outgoing::to).toList());
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO module_price_holds (tenant_id, module_key, price, from_date, until_date, ended) VALUES (?, 'fleet', 1, DATE '2027-01-01', DATE '2027-05-01', 'NOTICE')", zeta),
                "the database takes no end without its notice");
    }

    @Test @DisplayName("A second rise after the notice: on the day the company pays what the notice said, not more")
    void theNoticeIsAPromise() {
        newPrice("399");
        holds.end("fuel", MAY, new BigDecimal("399"), ann);
        newPrice("499");
        assertEquals("349.00", pays(zeta, "2027-04-01"));
        assertEquals("399.00", pays(zeta, "2027-05-01"));
        assertEquals("399.00", pays(zeta, "2028-01-01"));
        assertEquals("399.00", entry(zeta).nextPrice().exVat());
        assertEquals(1, holds.list().get(0).companies().stream().filter(c -> c.name().equals("Zeta")).count());
        clock.to("2027-05-03T09:00");
        assertEquals("R399.00", holds.preview("fuel", null).text().replaceAll("(?s).*Until then: (R[0-9.]+) .*", "$1"));
    }

    @Test @DisplayName("An announced change can be taken back; the company is told and keeps its price")
    void takenBack() {
        newPrice("399");
        holds.end("fuel", MAY, new BigDecimal("399"), ann);
        newPrice("499");
        post.sent.clear();
        assertEquals(2, holds.withdraw("fuel", ann).told());
        assertTrue(post.sent.get(0).subject().equals("The price of Fuel stays the same") && post.sent.get(0).text().contains("R349.00"));
        assertEquals("349.00", pays(zeta, "2028-01-01"));
        assertNull(entry(zeta).nextPrice());
        refused("NOTHING_ANNOUNCED", () -> holds.withdraw("fuel", ann));
    }

    @Test @DisplayName("Who gives the module up and takes it again later pays the price of that day; a trial is not held")
    void leavingEndsIt() {
        jdbc.update("UPDATE tenant_modules SET trial_ends_at = now() + interval '9 days', status = 'TRIAL' WHERE tenant_id = ?", yolanda);
        newPrice("399");
        assertEquals("399.00", pays(yolanda, "2027-06-01"));
        jdbc.update("UPDATE tenant_modules SET status = 'CANCELLED', access_until = now() - interval '1 day' WHERE tenant_id = ?", zeta);
        modules.activateModule(TenantId.of(zeta), "fuel", null, null);
        assertEquals("399.00", pays(zeta, "2027-02-11"));
    }

    @Test @DisplayName("A module that cost nothing stays free for whoever had it when it gets a price")
    void fromNothingToAPrice() {
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at) VALUES (?, 'accountant', 'ACTIVE', TIMESTAMP '2026-11-10 08:00')", zeta);
        try {
            prices.approve(ben.id(), ben.email(), prices.propose(ann.id(), ann.email(), "accountant", new BigDecimal("499"), null));
            assertEquals("0.00", jdbc.queryForObject("SELECT hf_module_price(?, 'accountant', DATE '2027-06-01')", BigDecimal.class, zeta).toPlainString());
            assertTrue(holds.list().stream().anyMatch(m -> m.moduleKey().equals("accountant")));
        } finally {
            jdbc.update("DELETE FROM module_price_holds"); jdbc.update("UPDATE module_catalogue SET monthly_price = 0 WHERE key = 'accountant'"); jdbc.update("DELETE FROM tenant_modules WHERE module_key = 'accountant' AND tenant_id = ?", zeta);
        }
    }
}
