package za.co.handyflow.platform.identity.onboarding;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.application.internal.AuthService;
import za.co.handyflow.platform.identity.application.internal.EmailVerificationService;
import za.co.handyflow.platform.identity.application.internal.UserManagementService;
import za.co.handyflow.platform.identity.dto.request.AcceptInvitationRequest;
import za.co.handyflow.platform.identity.dto.request.RegistrationRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.onboarding.Checklist.Item;
import za.co.handyflow.platform.identity.onboarding.Checklist.State;
import za.co.handyflow.platform.identity.verified.VerifiedEmail;
import za.co.handyflow.platform.identity.verified.VerifiedEmailPaths.Action;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Signing up, the checklist, the documents and who may send, against a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class SignUpIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    static final Set<String> ALL = Set.of("SETTINGS_MANAGE", "USER_INVITE", "ROLE_MANAGE", "USER_UPDATE", "APPROVALS_MANAGE", "INVOICE_CREATE", "FUEL_CONFIGURATION_MANAGE");

    @Autowired JdbcTemplate jdbc;
    @Autowired Registration registration;
    @Autowired Checklist checklist;
    @Autowired LegalDocuments legal;
    @Autowired MarketingConsents marketing;
    @Autowired AuthService auth;
    @Autowired EmailVerificationService verification;
    @Autowired VerifiedEmail verified;
    @Autowired UserManagementService users;

    final String word = "w" + UUID.randomUUID().toString().substring(0, 8);

    private List<UUID> current() { return legal.current().stream().map(LegalDocuments.Document::id).toList(); }

    private RegistrationRequest form(String name, String email, String size, List<String> modules, Map<String, Boolean> news) {
        return new RegistrationRequest("Thandi Mokoena", email, "a long password", name, " 011 555 0100 ", "FUEL", size, modules, current(), news, null);
    }

    private Registration.Registered signUp(String size, String... modules) { return registration.register(form("Zeta " + word, word + size.replaceAll("\\W", "x") + "@example.com", size, List.of(modules), null), "41.0.0.9"); }

    private static List<String> keys(Checklist.View v) { return v.items().stream().map(Item::key).toList(); }

    private static Item step(Checklist.View v, String key) { return v.items().stream().filter(i -> i.key().equals(key)).findFirst().orElseThrow(); }

    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    @Test @DisplayName("One call makes the company, the owner, the acceptance and the checklist")
    void signingUp() {
        Instant before = Instant.now().minusSeconds(5);
        Registration.Registered done = registration.register(form("Café " + word + " (Pty) Ltd", "  " + word.toUpperCase() + "@Example.com", "1", List.of("fuel"), Map.of("EMAIL", true, "SMS", false)), "41.0.0.9");
        UUID company = done.session().tenantId(), owner = done.session().userId();
        Map<String, Object> t = jdbc.queryForMap("SELECT * FROM tenants WHERE id = ?", company);
        assertEquals("cafe-" + word, t.get("slug"));
        assertEquals("FUEL", t.get("business_type"));
        assertEquals("1", t.get("size_band"));
        assertEquals("011 555 0100", t.get("phone"));   // M2: it was typed and never kept
        assertNull(t.get("email_check_from"));
        assertEquals(word + "@example.com", t.get("email"));
        assertEquals("Mokoena", jdbc.queryForObject("SELECT last_name FROM users WHERE id = ?", String.class, owner));

        List<Map<String, Object>> accepted = jdbc.queryForList("SELECT a.*, d.version AS seen FROM legal_acceptances a JOIN legal_documents d ON d.id = a.document_id WHERE a.user_id = ? ORDER BY a.doc_type", owner);
        assertEquals(List.of("PRIVACY", "TERMS"), accepted.stream().map(a -> a.get("doc_type")).toList());
        for (Map<String, Object> a : accepted) {
            assertEquals(a.get("seen"), a.get("version"));
            assertEquals("REGISTRATION", a.get("source"));
            assertEquals("41.0.0.9", a.get("ip_address"));
            Instant at = ((Timestamp) a.get("accepted_at")).toInstant();
            assertTrue(at.isAfter(before) && at.isBefore(Instant.now().plusSeconds(5)), at.toString());
        }
        // Only what was ticked is kept; a box left empty is not an answer.
        assertEquals(List.of("EMAIL"), jdbc.queryForList("SELECT channel FROM marketing_consents WHERE user_id = ? AND granted", String.class, owner));
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM marketing_consents WHERE user_id = ?", Integer.class, owner));

        assertEquals(List.of("MODULE:fuel", "MODULE:invoicing", "TWO_FACTOR"), keys(done.checklist()));
        assertEquals("Add your first tank", done.checklist().items().get(0).title());
        assertEquals(0L, done.checklist().done());
    }

    @Test @DisplayName("What cannot be right is refused before anything is made")
    void refusals() {
        long companies = jdbc.queryForObject("SELECT count(*) FROM tenants", Long.class);
        String mail = word + "@example.com";
        refused("VALIDATION_FAILED", () -> registration.register(form("Zeta", mail, "5", List.of(), null), null));
        refused("VALIDATION_FAILED", () -> registration.register(form("Zeta", mail, "1", List.of("fuel", "fleet", "hr", "clinic"), null), null));
        refused("VALIDATION_FAILED", () -> registration.register(form("Zeta", mail, "1", List.of("projects"), null), null));   // not sold
        refused("VALIDATION_FAILED", () -> registration.register(form("Zeta", mail, "1", List.of("accountant"), null), null));   // not offered, V1545
        refused("VALIDATION_FAILED", () -> registration.register(form("Zeta", mail, "1", List.of("nonsense"), null), null));
        RegistrationRequest f = form("Zeta", mail, "1", List.of(), null);
        refused("VALIDATION_FAILED", () -> registration.register(new RegistrationRequest(f.fullName(), mail, f.password(), "Zeta", null, "PIRATES", "1", null, f.acceptedDocuments(), null, null), null));
        refused("VALIDATION_FAILED", () -> registration.register(new RegistrationRequest(f.fullName(), mail, f.password(), "Zeta", null, "FUEL", "1", null, List.of(), null, null), null));
        refused("VERSION_CONFLICT", () -> registration.register(new RegistrationRequest(f.fullName(), mail, f.password(), "Zeta", null, "FUEL", "1", null, List.of(UUID.randomUUID(), f.acceptedDocuments().get(0)), null, null), null));
        assertEquals(companies, jdbc.queryForObject("SELECT count(*) FROM tenants", Long.class));
    }

    @Test @DisplayName("Two companies with one name get their own address; one email address is one company")
    void sameNameSameAddress() {
        AuthResponse a = signUp("1").session(), b = signUp("2-10").session();
        assertEquals("zeta-" + word, jdbc.queryForObject("SELECT slug FROM tenants WHERE id = ?", String.class, a.tenantId()));
        assertEquals("zeta-" + word + "-2", jdbc.queryForObject("SELECT slug FROM tenants WHERE id = ?", String.class, b.tenantId()));
        refused("ACCOUNT_EXISTS", () -> signUp("1"));
    }

    @Test @DisplayName("The checklist follows the size, sees what is done, and keeps what each person ticks")
    void checklists() {
        AuthResponse s = signUp("11-50", "fuel").session();
        UUID t = s.tenantId(), me = s.userId();
        Checklist.View v = checklist.of(t, me, ALL);
        assertEquals(List.of("MODULE:fuel", "MODULE:invoicing", "VERIFY_EMAIL", "BUSINESS_DETAILS", "LOGO", "BRANCHES", "DEPARTMENTS", "ROLES", "INVITE_TEAM", "IMPORT_PEOPLE", "APPROVAL_RULES", "BANK_ACCOUNT", "OPENING_BALANCES", "SINGLE_SIGN_ON", "TWO_FACTOR"), keys(v));
        assertTrue(step(v, "IMPORT_PEOPLE").must());
        assertFalse(step(v, "INVITE_TEAM").must());

        // Done in the records counts, whoever did it.
        jdbc.update("UPDATE tenants SET bank_account = '123', logo_url = 'x' WHERE id = ?", t);
        jdbc.update("INSERT INTO fuel_tanks (id, tenant_id, name, fuel_type, capacity_litres, current_litres) VALUES (gen_random_uuid(), ?, 'T1', 'DIESEL', 1000, 0)", t);
        v = checklist.of(t, me, Set.of("INVOICE_CREATE"));
        assertEquals(3L, v.done());
        assertTrue(step(v, "BANK_ACCOUNT").seen() && step(v, "MODULE:fuel").seen());
        assertFalse(step(v, "LOGO").mine());                       // someone else has to do it
        assertEquals("SETTINGS_MANAGE", step(v, "LOGO").who());
        refused("STEP_NOT_CHANGED", () -> checklist.set(t, me, ALL, "BANK_ACCOUNT", State.OPEN));

        // By hand: skip, tick and take back.
        assertEquals(State.SKIPPED, step(checklist.set(t, me, ALL, "BRANCHES", State.SKIPPED), "BRANCHES").state());
        assertEquals(State.DONE, step(checklist.set(t, me, ALL, "DEPARTMENTS", State.DONE), "DEPARTMENTS").state());
        assertEquals(State.OPEN, step(checklist.set(t, me, ALL, "BRANCHES", State.OPEN), "BRANCHES").state());
        assertEquals(me, jdbc.queryForObject("SELECT state_by FROM onboarding_items WHERE tenant_id = ? AND item_key = 'DEPARTMENTS'", UUID.class, t));
        refused("STEP_NOT_CHANGED", () -> checklist.set(t, me, ALL, "TWO_FACTOR", State.SKIPPED));
        refused("STEP_NOT_CHANGED", () -> checklist.set(t, me, ALL, "VERIFY_EMAIL", State.DONE));
        refused("NOT_FOUND", () -> checklist.set(t, me, ALL, "SETUP_CALL", State.DONE));   // not on this company's list

        // Another company's list is not touched by any of this.
        AuthResponse other = signUp("1").session();
        assertEquals(0L, checklist.of(other.tenantId(), other.userId(), ALL).done());
    }

    @Test @DisplayName("A module that is added later brings its first task; one that is cancelled takes it away")
    void modulesLater() {
        AuthResponse s = signUp("1", "fuel").session();
        SignUpDatabase.settled(jdbc, s.tenantId());
        jdbc.update("DELETE FROM tenant_modules WHERE tenant_id = ?", s.tenantId());
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status) VALUES (?, 'fuel', 'CANCELLED'), (?, 'fleet', 'TRIAL'), (?, 'crm', 'TRIAL')", s.tenantId(), s.tenantId(), s.tenantId());
        assertEquals(List.of("MODULE:fleet", "MODULE:invoicing", "TWO_FACTOR"), keys(checklist.of(s.tenantId(), s.userId(), ALL)));
        jdbc.update("UPDATE tenant_modules SET status = 'ACTIVE' WHERE tenant_id = ? AND module_key = 'fuel'", s.tenantId());
        assertTrue(keys(checklist.of(s.tenantId(), s.userId(), ALL)).contains("MODULE:fuel"));
    }

    @Test @DisplayName("A company from before the checklist has none")
    void older() {
        AuthResponse s = signUp("1").session();
        jdbc.update("UPDATE tenants SET size_band = NULL WHERE id = ?", s.tenantId());
        assertEquals(new Checklist.View(null, List.of(), 0, 0), checklist.of(s.tenantId(), s.userId(), ALL));
    }

    @Test @DisplayName("Inviting, sending and paying wait for the address; the link in the email opens them at once")
    void verifiedFirst() {
        AuthResponse s = signUp("2-10").session();
        for (Action a : Action.values()) refused("EMAIL_NOT_VERIFIED", () -> verified.require(s.tenantId(), s.userId(), a));
        verification.verifyEmail(jdbc.queryForObject("SELECT token FROM email_verification_tokens WHERE user_id = ?", String.class, s.userId()));
        verified.require(s.tenantId(), s.userId(), Action.SEND);
        assertTrue(step(checklist.of(s.tenantId(), s.userId(), ALL), "VERIFY_EMAIL").seen());
    }

    @Test @DisplayName("A company from before has its fourteen days")
    void verifiedLater() {
        AuthResponse s = signUp("1").session();
        jdbc.update("UPDATE tenants SET email_check_from = now() + interval '1 day' WHERE id = ?", s.tenantId());
        verified.require(s.tenantId(), s.userId(), Action.SEND);
        jdbc.update("UPDATE tenants SET email_check_from = now() - interval '1 minute' WHERE id = ?", s.tenantId());
        refused("EMAIL_NOT_VERIFIED", () -> verified.require(s.tenantId(), s.userId(), Action.SEND));
    }

    @Test @DisplayName("Signing in needs no company name, unless the address and password fit two companies")
    void signingIn() {
        AuthResponse a = signUp("1").session();
        String mail = a.email();
        assertEquals(a.userId(), auth.signIn(mail.toUpperCase(), "a long password", null).session().userId());
        assertThrows(IllegalArgumentException.class, () -> auth.signIn(mail, "wrong", null));
        assertThrows(IllegalArgumentException.class, () -> auth.signIn("nobody" + mail, "a long password", null));

        // The same person in another company, with the same password.
        AuthResponse b = registration.register(form("Alpha " + word, "other" + mail, "1", List.of(), null), null).session();
        jdbc.update("UPDATE users SET email = ? WHERE id = ?", mail, b.userId());
        AuthService.SignIn both = auth.signIn(mail, "a long password", null);
        assertNull(both.session());
        assertEquals(List.of("alpha-" + word, "zeta-" + word), both.companies().stream().map(AuthService.Company::slug).toList());
        assertEquals(b.userId(), auth.signIn(mail, "a long password", "alpha-" + word).session().userId());

        // A company that is suspended is not offered.
        jdbc.update("UPDATE tenants SET status = 'SUSPENDED' WHERE id = ?", a.tenantId());
        assertEquals(b.userId(), auth.signIn(mail, "a long password", null).session().userId());
    }

    @Test @DisplayName("Five wrong passwords pause the sign-in, also without a company name")
    void pause() {
        AuthResponse a = signUp("1").session();
        for (int i = 0; i < 4; i++) assertThrows(IllegalArgumentException.class, () -> auth.signIn(a.email(), "wrong", null));
        refused("LOGIN_LOCKED", () -> auth.signIn(a.email(), "wrong", null));
        refused("LOGIN_LOCKED", () -> auth.signIn(a.email(), "a long password", null));
        // An address that nobody has behaves the same, so that the pause tells nothing.
        String nobody = "nobody" + a.email();
        for (int i = 0; i < 4; i++) assertThrows(IllegalArgumentException.class, () -> auth.signIn(nobody, "wrong", null));
        refused("LOGIN_LOCKED", () -> auth.signIn(nobody, "wrong", null));
    }

    @Test @DisplayName("Someone who has an account joins with the password they have, and only with that")
    void joiningWithAnAccount() {
        AuthResponse owner = signUp("2-10").session();
        AuthResponse known = registration.register(form("Alpha " + word, "known" + word + "@example.com", "1", List.of(), null), null).session();
        String token = "t".repeat(20) + word;
        UUID role = jdbc.queryForObject("SELECT id FROM roles WHERE tenant_id = ? AND system_key = 'ADMINISTRATOR'", UUID.class, owner.tenantId());
        jdbc.update("INSERT INTO user_invitations (tenant_id, email, first_name, last_name, role_id, invited_by, expires_at, token_hash) VALUES (?, ?, 'K', 'N', ?, ?, ?, ?)",
                owner.tenantId(), known.email(), role, owner.userId(), Timestamp.from(Instant.now().plus(Duration.ofDays(1))), za.co.handyflow.platform.identity.domain.model.UserInvitation.hashToken(token));
        assertEquals(Boolean.TRUE, users.validateInvitationToken(token).hasAccount());
        assertThrows(HandyFlowException.class, () -> users.acceptInvitation(new AcceptInvitationRequest(token, "not my password", true, current())));
        AuthResponse joined = users.acceptInvitation(new AcceptInvitationRequest(token, "a long password", true, current()));
        assertEquals(owner.tenantId(), joined.tenantId());
        assertTrue(jdbc.queryForObject("SELECT email_verified FROM users WHERE id = ?", Boolean.class, joined.userId()));   // the link proved it
        assertEquals(2, jdbc.queryForObject("SELECT count(*)::int FROM legal_acceptances WHERE user_id = ? AND source = 'INVITATION'", Integer.class, joined.userId()));
        assertEquals(2, auth.signIn(known.email(), "a long password", null).companies().size());
    }

    @Test @DisplayName("A new version is asked for once; what was published stays as it is")
    void documents() {
        AuthResponse s = signUp("1").session();
        assertEquals(List.of(), legal.pending(s.userId()));   // a placeholder is recorded and never asked for, a real one was just accepted
        int before = legal.current().get(0).version();
        refused("VALIDATION_FAILED", () -> legal.publish("TERMS", "Terms", "too short", null));
        assertEquals(before + 1, legal.publish("TERMS", "Terms of Service", "# Terms\n\n" + "These are test words. ".repeat(20), null).version());
        LegalDocuments.Document now = legal.pending(s.userId()).get(0);
        assertEquals(before + 1, now.version());
        UUID old = jdbc.queryForObject("SELECT id FROM legal_documents WHERE doc_type = 'TERMS' AND version = ?", UUID.class, before);
        refused("VERSION_CONFLICT", () -> legal.accept(s.tenantId(), s.userId(), List.of(old), LegalDocuments.Source.PROMPT, null));
        legal.accept(s.tenantId(), s.userId(), List.of(now.id()), LegalDocuments.Source.PROMPT, null);
        legal.accept(s.tenantId(), s.userId(), List.of(now.id()), LegalDocuments.Source.PROMPT, null);   // twice is once
        assertEquals(List.of(), legal.pending(s.userId()));
        assertEquals(List.of(before, before + 1), jdbc.queryForList("SELECT version FROM legal_acceptances WHERE user_id = ? AND doc_type = 'TERMS' ORDER BY version", Integer.class, s.userId()));
        assertThrows(RuntimeException.class, () -> jdbc.update("UPDATE legal_documents SET body = 'other words' WHERE id = ?", now.id()));
        assertThrows(RuntimeException.class, () -> jdbc.update("DELETE FROM legal_documents WHERE id = ?", now.id()));
    }

    @Test @DisplayName("Consent to news is given and taken back by channel, and every answer is kept")
    void news() {
        AuthResponse s = signUp("1").session();
        assertTrue(marketing.of(s.userId()).stream().noneMatch(MarketingConsents.Consent::granted));
        marketing.record(s.tenantId(), s.userId(), Map.of("SMS", true), MarketingConsents.Source.PROFILE);
        marketing.record(s.tenantId(), s.userId(), Map.of("SMS", false), MarketingConsents.Source.PROFILE);
        assertTrue(marketing.of(s.userId()).stream().noneMatch(MarketingConsents.Consent::granted));
        assertEquals(List.of(true, false), jdbc.queryForList("SELECT granted FROM marketing_consents WHERE user_id = ? ORDER BY recorded_at", Boolean.class, s.userId()));
        refused("VALIDATION_FAILED", () -> marketing.record(s.tenantId(), s.userId(), Map.of("PIGEON", true), MarketingConsents.Source.PROFILE));
    }

    @Test @DisplayName("The page offers only modules that are sold, and suggests without choosing")
    void options() {
        Registration.Options o = registration.options();
        assertEquals(List.of("1", "2-10", "11-50", "51-250", "250+"), o.sizeBands());
        assertEquals(3, o.mostModules());
        Set<String> sold = Set.copyOf(jdbc.queryForList("SELECT key FROM module_catalogue WHERE kind = 'SOLD' AND active AND is_active", String.class));
        for (Registration.BusinessType t : o.businessTypes()) assertTrue((!t.suggested().isEmpty() || t.code().equals("RECRUITMENT")) && sold.containsAll(t.suggested()), t.code() + t.suggested());   // the only module for a recruitment agency has no price yet
        assertTrue(sold.contains("bookkeeping") && !sold.contains("accountant") && !sold.contains("recruitmentagency"));
    }
}
