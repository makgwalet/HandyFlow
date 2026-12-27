package za.co.handyflow.platform.admin.application.internal;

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
import za.co.handyflow.platform.admin.SupportAccessFacade.Visit;
import za.co.handyflow.platform.admin.application.internal.SupportSessions.Emergency;
import za.co.handyflow.platform.admin.application.internal.SupportSessions.Open;
import za.co.handyflow.platform.admin.application.internal.SupportSessions.Session;
import za.co.handyflow.platform.admin.application.internal.SupportSessions.Staff;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SupportGate.Hidden;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Support sessions, emergency access and prices on a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class SupportSessionsIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    static final String CUSTOMERS = "/api/v1/crm/customers", PATIENTS = "/api/v1/clinic/patients", PAY = "/api/v1/hr/pay-runs";

    @Autowired JdbcTemplate jdbc;
    @Autowired SupportSessions sessions;
    @Autowired PriceProposals prices;
    @MockitoBean EmailService email;

    private UUID tenant, other;
    private String slug;
    private Staff sam, thandi;

    @BeforeEach void aCompanyAndTwoStaff() {
        tenant = company();
        other = company();
        slug = "s-" + tenant;
        sam = staff("sam");
        thandi = staff("thandi");
    }

    private Session open(Staff who, int minutes, String... modules) { return sessions.open(who, new Open(slug, "HF-1042", "The invoice list stays empty", List.of(modules), minutes), "10.0.0.1"); }

    private String code(UUID session, UUID company, String method, String path) { return sessions.ask(session, company, method, path).code(); }

    @Test @DisplayName("No session means no customer data: never opened, ended, run out, or of another company")
    void noSessionNoData() {
        assertEquals("SUPPORT_SESSION_ENDED", code(UUID.randomUUID(), tenant, "GET", CUSTOMERS));
        Session s = open(sam, 30, "crm");
        assertNull(code(s.id(), tenant, "GET", CUSTOMERS));
        assertEquals("SUPPORT_SESSION_ENDED", code(s.id(), other, "GET", CUSTOMERS), "a session is for one company");
        sessions.end(s.id(), "sam");
        assertEquals("SUPPORT_SESSION_ENDED", code(s.id(), tenant, "GET", CUSTOMERS), "ended is closed at the next click");
        Session late = open(sam, 60, "crm");
        jdbc.update("UPDATE admin_impersonation_sessions SET expires_at = now() - interval '1 second' WHERE id = ?", late.id());
        assertEquals("SUPPORT_SESSION_ENDED", code(late.id(), tenant, "GET", CUSTOMERS));
        Session asked = sessions.askEmergency(sam, new Emergency(slug, "Payments are being changed right now by a stranger", List.of("crm"), List.of(), 60), null);
        assertEquals("SUPPORT_SESSION_ENDED", code(asked.id(), tenant, "GET", CUSTOMERS), "asking opens nothing");
    }

    @Test @DisplayName("A session needs a ticket, a reason, modules, and lasts at most 60 minutes")
    void whatItNeeds() {
        assertRefused("TICKET_REQUIRED", () -> sessions.open(sam, new Open(slug, " ", "The invoice list stays empty", List.of("crm"), 30), null));
        assertRefused("REASON_REQUIRED", () -> sessions.open(sam, new Open(slug, "HF-1", "help", List.of("crm"), 30), null));
        assertRefused("VALIDATION_FAILED", () -> sessions.open(sam, new Open(slug, "HF-1", "The invoice list stays empty", List.of(), 30), null));
        assertRefused("VALIDATION_FAILED", () -> sessions.open(sam, new Open(slug, "HF-1", "The invoice list stays empty", List.of("everything"), 30), null));
        assertRefused("VALIDATION_FAILED", () -> open(sam, 61, "crm"));
        Session s = open(sam, 60, "crm");
        assertTrue(s.expiresAt().isAfter(s.askedAt().plusSeconds(59 * 60)) && s.expiresAt().isBefore(s.askedAt().plusSeconds(61 * 60)));
        assertThrows(RuntimeException.class, () -> jdbc.update("UPDATE admin_impersonation_sessions SET minutes = 61 WHERE id = ?", s.id()), "the database refuses it too");
        assertRefused("SESSION_OPEN", () -> open(sam, 10, "crm"));
    }

    @Test @DisplayName("Only the chosen modules, only looking, and health and pay stay hidden until the customer allows them")
    void hidden() {
        Session s = open(sam, 30, "crm", "clinic", "hr");
        assertEquals("SUPPORT_MODULE_CLOSED", code(s.id(), tenant, "GET", "/api/v1/invoicing/invoices"));
        assertEquals("SUPPORT_READ_ONLY", code(s.id(), tenant, "POST", CUSTOMERS));
        assertEquals("SUPPORT_HIDDEN", code(s.id(), tenant, "GET", PATIENTS));
        assertEquals("SUPPORT_HIDDEN", code(s.id(), tenant, "GET", PAY));
        assertEquals(Set.of(Hidden.values()), sessions.ask(s.id(), tenant, "GET", CUSTOMERS).hidden());
        jdbc.update("INSERT INTO support_data_permissions (tenant_id, shows, until_at, allowed_by) VALUES (?, 'HEALTH', now() + interval '1 hour', ?)", tenant, UUID.randomUUID());
        assertNull(code(s.id(), tenant, "GET", PATIENTS));
        assertEquals("SUPPORT_HIDDEN", code(s.id(), tenant, "GET", PAY), "one kind was allowed, not the other");
        assertEquals(Set.of(Hidden.PAYROLL, Hidden.IDENTITY), sessions.ask(s.id(), tenant, "GET", CUSTOMERS).hidden());
        jdbc.update("UPDATE support_data_permissions SET withdrawn_at = now() WHERE tenant_id = ?", tenant);
        assertEquals("SUPPORT_HIDDEN", code(s.id(), tenant, "GET", PATIENTS), "at once, in the middle of the session");
    }

    @Test @DisplayName("The customer sees every session, with every address, and nobody else's")
    void theCustomerSeesEverySession() {
        Session one = open(sam, 30, "crm");
        code(one.id(), tenant, "GET", CUSTOMERS);
        code(one.id(), tenant, "GET", CUSTOMERS);
        code(one.id(), tenant, "GET", PATIENTS);
        sessions.end(one.id(), "sam");
        Session two = open(thandi, 10, "crm");
        Session emergency = sessions.approve(thandi, sessions.askEmergency(sam, new Emergency(slug, "Payments are being changed right now by a stranger", List.of("crm"), List.of("IDENTITY"), 60), null).id());
        jdbc.update("INSERT INTO admin_impersonation_sessions (id, admin_user_id, tenant_id, admin_email, tenant_slug, started_at, state) VALUES (gen_random_uuid(), ?, ?, 'old@handyflow.co.za', ?, now() - interval '1 year', 'ENDED')", sam.id(), tenant, slug);
        jdbc.update("UPDATE admin_impersonation_sessions SET started_at = now() - interval '2 hours', expires_at = now() - interval '1 hour' WHERE id = ?", two.id());   // it ran out and nobody wrote it down

        List<Visit> seen = sessions.visits(tenant, null, 200);
        assertEquals(jdbc.queryForObject("SELECT count(*)::int FROM admin_impersonation_sessions WHERE tenant_id = ? AND state NOT IN ('ASKED', 'REFUSED')", Integer.class, tenant), seen.size());
        assertEquals(4, seen.size());
        Visit first = seen.stream().filter(v -> v.id().equals(one.id())).findFirst().orElseThrow();
        assertEquals("HF-1042", first.ticket());
        assertEquals(2, first.looks().size());
        assertTrue(first.looks().stream().anyMatch(l -> l.path().equals(CUSTOMERS) && l.times() == 2 && l.refused() == null));
        assertTrue(first.looks().stream().anyMatch(l -> l.path().equals(PATIENTS) && "SUPPORT_MODULE_CLOSED".equals(l.refused())));
        assertFalse(seen.stream().filter(v -> v.id().equals(two.id())).findFirst().orElseThrow().open());
        Visit e = seen.stream().filter(v -> v.id().equals(emergency.id())).findFirst().orElseThrow();
        assertTrue(e.emergency() && e.approvedBy().equals(thandi.email()) && e.shows().equals(List.of("IDENTITY")) && e.review().startsWith("DUE "));
        assertEquals(seen.subList(1, 4), sessions.visits(tenant, seen.get(0).from(), 200), "older ones, page by page");
        assertEquals(List.of(), sessions.visits(other, null, 200));
    }

    @Test @DisplayName("The owner is told of each session")
    void theOwnerIsTold() {
        Session s = open(sam, 30, "crm");
        assertNull(s.toldAt());
        sessions.tellOwnersNow();
        Session told = sessions.one(s.id());
        assertNotNull(told.toldAt());
        assertEquals(1, told.toldTo());
    }

    @Test @DisplayName("Emergency access: someone else agrees, someone else reviews, and the review is due in five working days")
    void emergency() {
        Session asked = sessions.askEmergency(sam, new Emergency(slug, "Payments are being changed right now by a stranger", List.of("crm", "hr"), List.of("PAYROLL"), 60), null);
        assertEquals("ASKED", asked.state());
        assertRefused("SECOND_PERSON", () -> sessions.approve(sam, asked.id()));
        assertThrows(RuntimeException.class, () -> jdbc.update("UPDATE admin_impersonation_sessions SET state = 'OPEN', approved_by = admin_user_id WHERE id = ?", asked.id()), "the database refuses it too");
        assertThrows(RuntimeException.class, () -> jdbc.update("UPDATE admin_impersonation_sessions SET state = 'OPEN' WHERE id = ?", asked.id()));
        Session open = sessions.approve(thandi, asked.id());
        assertTrue(open.open());
        assertNotNull(open.reviewDue());
        assertNull(code(open.id(), tenant, "GET", PAY), "two people agreed that pay may be seen");
        assertRefused("NOTHING_TO_REVIEW", () -> sessions.review(thandi, open.id(), "Looked at the pay runs, it was needed"));
        sessions.end(open.id(), "sam");
        assertRefused("SECOND_PERSON", () -> sessions.review(sam, open.id(), "Looked at the pay runs, it was needed"));
        assertNotNull(sessions.review(thandi, open.id(), "Looked at the pay runs, it was needed").reviewedAt());
    }

    @Test @DisplayName("The link works once, only for the person who opened the session, and gives reading rights only")
    void link() {
        Session s = open(sam, 30, "crm");
        assertRefused("SESSION_ENDED", () -> sessions.link(thandi, s.id()));
        String code = sessions.link(sam, s.id()).split("#")[1];
        SupportSessions.View v = sessions.exchange(code);
        assertEquals(tenant, v.tenantId());
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM permissions WHERE NOT is_read_only AND name = ANY(string_to_array(?, ','))", Integer.class, String.join(",", v.permissions())));
        assertRefused("CODE_USED", () -> sessions.exchange(code));
        assertRefused("CODE_USED", () -> sessions.exchange("x".repeat(43)));
        String late = sessions.link(sam, s.id()).split("#")[1];
        jdbc.update("UPDATE admin_impersonation_sessions SET code_until = now() - interval '1 second' WHERE id = ?", s.id());
        assertRefused("CODE_USED", () -> sessions.exchange(late));
    }

    @Test @DisplayName("Nobody approves a price of their own, and nothing changes before someone else does")
    void prices() {
        BigDecimal before = jdbc.queryForObject("SELECT monthly_price FROM module_catalogue WHERE key = 'fleet'", BigDecimal.class);
        UUID id = prices.propose(sam.id(), sam.email(), "fleet", before.add(BigDecimal.TEN), "Cost of maps");
        assertEquals(0, before.compareTo(jdbc.queryForObject("SELECT monthly_price FROM module_catalogue WHERE key = 'fleet'", BigDecimal.class)));
        assertRefused("PRICE_WAITING", () -> prices.propose(thandi.id(), thandi.email(), "fleet", BigDecimal.ONE, null));
        assertRefused("SECOND_PERSON", () -> prices.approve(sam.id(), sam.email(), id));
        prices.approve(thandi.id(), thandi.email(), id);
        assertEquals(0, before.add(BigDecimal.TEN).compareTo(jdbc.queryForObject("SELECT monthly_price FROM module_catalogue WHERE key = 'fleet'", BigDecimal.class)));
        assertRefused("PRICE_NOT_PENDING", () -> prices.approve(thandi.id(), thandi.email(), id));
        UUID own = prices.propose(sam.id(), sam.email(), "fleet", before, null);
        prices.refuse(sam.id(), sam.email(), own);
        assertEquals("WITHDRAWN", jdbc.queryForObject("SELECT state FROM module_price_proposals WHERE id = ?", String.class, own));
    }

    private static void assertRefused(String code, Runnable work) { assertEquals(code, assertThrows(HandyFlowException.class, work::run).getErrorCode()); }

    private UUID company() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Watched', ?, ?, 'ACTIVE')", id, id, "s-" + id, id + "@example.com");
        return id;
    }

    private Staff staff(String name) {
        UUID id = UUID.randomUUID();
        String mail = name + "-" + id + "@handyflow.co.za";
        jdbc.update("INSERT INTO admin_users (id, email, password_hash, full_name, role) VALUES (?, ?, 'x', ?, 'SUPERADMIN')", id, mail, name);
        return new Staff(id, mail, name);
    }
}
