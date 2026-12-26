package za.co.handyflow.platform.identity.access;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.MembershipFacade;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.TwoCompanies;
import za.co.handyflow.platform.identity.access.RoleAssignments.Assignment;
import za.co.handyflow.platform.identity.access.RoleAssignments.Give;
import za.co.handyflow.platform.identity.access.RoleAssignments.State;
import za.co.handyflow.platform.identity.accounts.Accounts;
import za.co.handyflow.platform.identity.application.internal.AuthService;
import za.co.handyflow.platform.identity.application.internal.RefreshTokenService;
import za.co.handyflow.platform.identity.application.internal.UserManagementService;
import za.co.handyflow.platform.identity.dto.request.InviteUserRequest;
import za.co.handyflow.platform.identity.dto.request.UpdateUserRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.shared.ApprovalLimits;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.MembershipVersions;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Roles with a giver, dates and a limit; Owners; the end of a membership; and how fast all of it works. Against a real database; needs Docker, skipped without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class RoleAssignmentsIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired Registration registration;
    @Autowired LegalDocuments legal;
    @Autowired PasswordEncoder passwords;
    @Autowired Accounts accounts;
    @Autowired AuthService auth;
    @Autowired RefreshTokenService refresh;
    @Autowired UserManagementService users;
    @Autowired RoleAssignments assignments;
    @Autowired Memberships memberships;
    @Autowired AccessExplanation explanation;
    @Autowired MembershipRights rights;
    @Autowired ApprovalLimits limits;

    AuthResponse zeta, omega;
    TenantId z, o;
    UUID owner, sipho, fuel;
    String email;
    MembershipVersions elsewhere;   // another server: it is never told, so only its 15 seconds count
    long time = 1_000_000;

    @BeforeEach void aCompany() {
        zeta = TwoCompanies.company(registration, legal); omega = TwoCompanies.company(registration, legal);
        z = TenantId.of(zeta.tenantId()); o = TenantId.of(omega.tenantId()); owner = zeta.userId();
        email = "s" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        sipho = TwoCompanies.person(jdbc, zeta.tenantId(), email, passwords.encode("the password"), true);
        fuel = TwoCompanies.role(jdbc, zeta.tenantId(), "FUEL DISPATCHER", "FUEL_READ");
        elsewhere = new MembershipVersions(jdbc, true, () -> time);
        actAs(owner);
    }

    @AfterEach void leave() { TwoCompanies.nobody(); }

    private void actAs(UUID person) { TwoCompanies.as(jdbc, zeta.tenantId(), person); }
    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }
    private static Give plain(UUID role) { return new Give(role, "covers for Anele", null, null, null); }
    private UUID system(TenantId t, String key) { return jdbc.queryForObject("SELECT id FROM roles WHERE tenant_id = ? AND system_key = ?", UUID.class, t.getValue(), key); }
    private boolean can(UUID person, String permission) { return rights.of(person).permissions().contains(permission); }
    private UUID administrator() {
        UUID a = TwoCompanies.person(jdbc, zeta.tenantId(), "a" + email, passwords.encode("x"), true);
        assignments.give(z, owner, a, plain(system(z, "ADMINISTRATOR")));
        return a;
    }

    @Test @DisplayName("A role is given with giver and reason, counts at once, and its removal stays in the history")
    void giveAndTake() {
        Assignment a = assignments.give(z, owner, sipho, plain(fuel));
        assertEquals(State.LIVE, a.state());
        assertEquals(owner, a.givenBy());
        assertEquals("covers for Anele", a.reason());
        assertTrue(can(sipho, "FUEL_READ"));
        refused("ROLE_HELD_ALREADY", () -> assignments.give(z, owner, sipho, plain(fuel)));
        assignments.take(z, owner, sipho, a.id(), "Anele is back");
        assertFalse(can(sipho, "FUEL_READ"));
        Assignment closed = assignments.of(z, sipho).stream().filter(x -> x.id().equals(a.id())).findFirst().orElseThrow();
        assertEquals(State.TAKEN, closed.state());
        assertEquals("Anele is back", closed.takenReason());
        refused("ALREADY_ENDED", () -> assignments.take(z, owner, sipho, a.id(), "again"));
        assertEquals(State.LIVE, assignments.give(z, owner, sipho, plain(fuel)).state());
        assertEquals(List.of("ROLE_GIVEN", "ROLE_TAKEN", "ROLE_GIVEN"), jdbc.queryForList("SELECT action FROM access_audit_events WHERE target_id = ? ORDER BY occurred_at", String.class, sipho));
    }

    @Test @DisplayName("A role counts only between its dates, also for the queries that read user_roles")
    void dates() {
        Instant soon = Instant.now().plus(Duration.ofDays(1)), later = Instant.now().plus(Duration.ofDays(30));
        Assignment a = assignments.give(z, owner, sipho, new Give(fuel, "maternity cover", soon, later, null));
        assertEquals(State.PLANNED, a.state());
        assertFalse(can(sipho, "FUEL_READ"));
        jdbc.update("UPDATE role_assignments SET starts_at = now() - interval '2 hours' WHERE id = ?", a.id());
        assertTrue(can(sipho, "FUEL_READ"));
        jdbc.update("UPDATE role_assignments SET ends_at = now() - interval '1 hour' WHERE id = ?", a.id());
        assertFalse(can(sipho, "FUEL_READ"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM user_roles WHERE user_id = ? AND role_id = ?", Integer.class, sipho, fuel));
        assertEquals(State.LIVE, assignments.give(z, owner, sipho, plain(fuel)).state());   // one that ran out does not stand in the way
        refused("DATES_WRONG", () -> assignments.give(z, owner, sipho, new Give(TwoCompanies.role(jdbc, zeta.tenantId(), "X"), "x", later, soon, null)));
        refused("REASON_REQUIRED", () -> assignments.give(z, owner, sipho, new Give(fuel, " ", null, null, null)));
    }

    @Test @DisplayName("Removal works within 15 seconds on a server that is not told, and only for that person")
    void within15Seconds() {
        Assignment a = assignments.give(z, owner, sipho, plain(fuel));
        MembershipRights.Now token = rights.of(sipho), other = rights.of(owner);
        assertFalse(elsewhere.refuses(sipho, token.version(), token.readAt()));
        assertFalse(elsewhere.refuses(owner, other.version(), other.readAt()));
        assignments.take(z, owner, sipho, a.id(), "left the depot");
        time += MembershipVersions.TTL_MS - 1;
        assertFalse(elsewhere.refuses(sipho, token.version(), token.readAt()));   // still the remembered answer
        time += 1;
        assertTrue(elsewhere.refuses(sipho, token.version(), token.readAt()));
        assertFalse(elsewhere.refuses(owner, other.version(), other.readAt()));
        MembershipRights.Now renewed = rights.of(sipho);
        assertFalse(elsewhere.refuses(sipho, renewed.version(), renewed.readAt()));
        assertFalse(renewed.permissions().contains("FUEL_READ"));
    }

    @Test @DisplayName("A role that runs out by its date, a suspension, and a change of the role itself refuse older tokens too")
    void everythingRaisesIt() {
        Assignment a = assignments.give(z, owner, sipho, new Give(fuel, "x", null, Instant.now().plus(Duration.ofDays(1)), null));
        MembershipRights.Now t = rights.of(sipho);
        jdbc.update("ALTER TABLE role_assignments DISABLE TRIGGER role_assignments_changed");   // as if only time had passed
        jdbc.update("UPDATE role_assignments SET starts_at = now() - interval '1 day', ends_at = now() WHERE id = ?", a.id());
        jdbc.update("ALTER TABLE role_assignments ENABLE TRIGGER role_assignments_changed");
        assertEquals(t.version(), rights.of(sipho).version());
        assertTrue(new MembershipVersions(jdbc, true).refuses(sipho, t.version(), t.readAt()));

        MembershipRights.Now u = rights.of(sipho);
        jdbc.update("DELETE FROM role_permissions WHERE role_id IN (SELECT role_id FROM user_roles WHERE user_id = ?)", sipho);
        TwoCompanies.role(jdbc, zeta.tenantId(), "EMPLOYEE", "INVOICE_READ");
        assertTrue(new MembershipVersions(jdbc, true).refuses(sipho, u.version(), u.readAt()));

        MembershipRights.Now v = rights.of(sipho);
        assertFalse(new MembershipVersions(jdbc, true).refuses(sipho, v.version(), v.readAt()));
        users.setUserStatus(z, sipho, false, owner);
        assertTrue(new MembershipVersions(jdbc, true).refuses(sipho, Integer.MAX_VALUE, Long.MAX_VALUE));   // whatever the token says
        assertFalse(new MembershipVersions(jdbc, false).refuses(sipho, 0, 0));                               // switched off: only reported
    }

    @Test @DisplayName("Nobody gives what they do not have, changes themselves, or touches somebody of another company")
    void ceilingAndTenant() {
        UUID clerk = TwoCompanies.person(jdbc, zeta.tenantId(), "c" + email, passwords.encode("x"), true);
        assignments.give(z, owner, clerk, plain(TwoCompanies.role(jdbc, zeta.tenantId(), "TEAM LEAD", "USER_UPDATE", "USER_READ")));
        actAs(clerk);
        refused("GRANT_ABOVE_AUTHORITY", () -> assignments.give(z, clerk, sipho, plain(fuel)));
        refused("GRANT_ABOVE_AUTHORITY", () -> assignments.give(z, clerk, clerk, plain(fuel)));
        actAs(owner);
        refused("GRANT_ABOVE_AUTHORITY", () -> assignments.give(z, owner, owner, plain(fuel)));
        UUID theirs = TwoCompanies.role(jdbc, omega.tenantId(), "THEIRS");
        Assignment a = assignments.give(z, owner, sipho, plain(fuel));
        refused("NOT_FOUND", () -> assignments.give(z, owner, sipho, plain(theirs)));
        refused("NOT_FOUND", () -> assignments.give(z, owner, omega.userId(), plain(fuel)));
        refused("NOT_FOUND", () -> assignments.of(o, sipho));
        refused("NOT_FOUND", () -> assignments.take(o, omega.userId(), sipho, a.id(), "x"));
        refused("NOT_FOUND", () -> assignments.take(z, owner, zeta.userId().equals(owner) ? TwoCompanies.person(jdbc, zeta.tenantId(), "d" + email, "x", true) : owner, a.id(), "x"));
        refused("NOT_FOUND", () -> explanation.explain(o, sipho, null));
        refused("NOT_FOUND", () -> memberships.end(o, omega.userId(), sipho, null, "x"));
        assertThrows(RuntimeException.class, () -> jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", sipho, theirs));
    }

    @Test @DisplayName("A new company has an Owner with everything, and an Administrator role without approvals that nobody holds")
    void newCompany() {
        assertTrue(assignments.isOnlyOwner(z, owner));
        assertTrue(can(owner, "AP_APPROVE"));
        List<String> admin = jdbc.queryForList("SELECT p.name FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = ?", String.class, system(z, "ADMINISTRATOR"));
        assertTrue(admin.containsAll(List.of("USER_INVITE", "ROLE_MANAGE", "SETTINGS_MANAGE")));
        for (String p : List.of("AP_APPROVE", "AP_PAY", "PAYROLL_APPROVE", "INVOICE_REFUND", "BILLING_MANAGE", "ACCOUNTING_PERIOD_REOPEN", "HR_SENSITIVE_READ")) assertFalse(admin.contains(p), p);
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM user_roles WHERE role_id = ?", Integer.class, system(z, "ADMINISTRATOR")));
    }

    @Test @DisplayName("An administrator cannot make, change, suspend or end an Owner, or invite one, even with every right")
    void ownersOnly() {
        UUID admin = administrator();
        UUID all = TwoCompanies.role(jdbc, zeta.tenantId(), "ALL RIGHTS");
        jdbc.update("INSERT INTO role_permissions SELECT ?, id FROM permissions", all);
        assignments.give(z, owner, admin, plain(all));
        actAs(admin);
        refused("OWNER_ONLY", () -> assignments.give(z, admin, sipho, plain(system(z, "OWNER"))));
        refused("OWNER_ONLY", () -> assignments.give(z, admin, owner, plain(fuel)));
        refused("OWNER_ONLY", () -> users.updateUser(z, sipho, new UpdateUserRequest(null, null, null, null, null, system(z, "OWNER"))));
        refused("OWNER_ONLY", () -> users.setUserStatus(z, owner, false, admin));
        refused("OWNER_ONLY", () -> memberships.end(z, admin, owner, null, "x"));
        refused("OWNER_ONLY", () -> users.inviteUser(z, admin, new InviteUserRequest("new" + email, "N", "N", null, null, system(z, "OWNER"))));
        refused("ROLE_IS_SYSTEM", () -> users.updateRolePermissions(z, system(z, "ADMINISTRATOR"), java.util.Set.of()));
    }

    @Test @DisplayName("There is always an Owner: not demoted, suspended, ended or left with an end date, and the database agrees")
    void lastOwner() {
        assignments.give(z, owner, sipho, plain(system(z, "OWNER")));
        Assignment first = assignments.of(z, owner).get(0);
        actAs(sipho);
        refused("OWNER_HAS_NO_END", () -> assignments.change(z, sipho, owner, first.id(), Instant.now().plusSeconds(60), null, "x"));
        assignments.take(z, sipho, owner, first.id(), "hands over");   // with two it works
        assertTrue(assignments.isOnlyOwner(z, sipho));
        assertThrows(RuntimeException.class, () -> tx.executeWithoutResult(s -> jdbc.update("UPDATE role_assignments SET revoked_at = now() WHERE membership_id = ?", sipho)));
        assertThrows(RuntimeException.class, () -> tx.executeWithoutResult(s -> jdbc.update("UPDATE users SET status = 'INACTIVE' WHERE id = ?", sipho)));
        assertThrows(RuntimeException.class, () -> tx.executeWithoutResult(s -> jdbc.update("UPDATE users SET ends_at = now() + interval '1 day' WHERE id = ?", sipho)));
        assertThrows(RuntimeException.class, () -> tx.executeWithoutResult(s -> jdbc.update("UPDATE role_assignments SET ends_at = now() + interval '1 day' WHERE membership_id = ? AND role_id = ?", sipho, system(z, "OWNER"))));
        assertEquals(MembershipFacade.Outcome.ONLY_OWNER, memberships.employmentEnds(z, sipho, BusinessTime.sastToday().minusDays(1), owner));
        assertTrue(assignments.isOnlyOwner(z, sipho));
    }

    @Test @DisplayName("Two Owners who take the role from each other at the same moment: one of them stays")
    void ownersAtOnce() throws Exception {
        assignments.give(z, owner, sipho, plain(system(z, "OWNER")));
        java.util.concurrent.CyclicBarrier both = new java.util.concurrent.CyclicBarrier(2);
        java.util.function.Function<UUID, Thread> demote = who -> new Thread(() -> {
            try { tx.executeWithoutResult(s -> { jdbc.update("UPDATE role_assignments SET revoked_at = now() WHERE membership_id = ? AND role_id = ?", who, system(z, "OWNER")); meet(both); }); } catch (RuntimeException e) { /* the second one is refused */ }
        });
        Thread a = demote.apply(owner), b = demote.apply(sipho);
        a.start(); b.start(); a.join(); b.join();
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM user_roles WHERE role_id = ?", Integer.class, system(z, "OWNER")));
    }

    private static void meet(java.util.concurrent.CyclicBarrier b) { try { b.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception e) { throw new IllegalStateException(e); } }

    @Test @DisplayName("Employment that ended closes this membership at once, with its sessions and roles, and leaves the other company alone")
    void employmentEnds() {
        accounts.confirmed(sipho);
        UUID atOmega = TwoCompanies.person(jdbc, omega.tenantId(), email, jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, sipho), true);
        accounts.confirmed(atOmega);
        String here = refresh.issue(sipho, zeta.tenantId(), null, null, "Chrome").rawToken();
        refresh.issue(atOmega, omega.tenantId(), null, null, "Chrome");
        MembershipRights.Now token = rights.of(sipho), there = rights.of(atOmega);

        assertEquals(MembershipFacade.Outcome.ENDED, memberships.employmentEnds(z, sipho, BusinessTime.sastToday().minusDays(1), owner));
        assertTrue(elsewhere.refuses(sipho, token.version(), token.readAt()));
        assertThrows(HandyFlowException.class, () -> refresh.refresh(here, null, null, "Chrome"));
        assertEquals(List.of(), jdbc.queryForList("SELECT role_id FROM user_roles WHERE user_id = ?", UUID.class, sipho));
        assertFalse(elsewhere.refuses(atOmega, there.version(), there.readAt()));
        assertEquals(1, refresh.countActiveSessions(atOmega));
        assertEquals(atOmega, auth.signIn(email, "the password", null).session().userId());
        refused("COMPANY_CLOSED", () -> auth.switchTo(atOmega, sipho));
        assertEquals(MembershipFacade.Outcome.NOT_A_MEMBER, memberships.employmentEnds(z, sipho, BusinessTime.sastToday(), owner));
        assertEquals(MembershipFacade.Outcome.NOT_A_MEMBER, memberships.employmentEnds(o, sipho, BusinessTime.sastToday(), owner));

        users.setUserStatus(z, sipho, true, owner);   // back again: signs in, but the old roles do not come back by themselves
        assertTrue(rights.of(sipho).active());
        assertEquals(java.util.Set.of(), rights.of(sipho).permissions());
    }

    @Test @DisplayName("A last day in the future ends access when the day is over, also before the job has run")
    void endsLater() {
        assertEquals(MembershipFacade.Outcome.WILL_END, memberships.employmentEnds(z, sipho, BusinessTime.sastToday(), owner));
        MembershipRights.Now token = rights.of(sipho);
        assertFalse(new MembershipVersions(jdbc, true).refuses(sipho, token.version(), token.readAt()));
        assertNotNull(auth.signIn(email, "the password", null).session());
        jdbc.update("UPDATE users SET ends_at = now() WHERE id = ?", sipho);
        assertTrue(new MembershipVersions(jdbc, true).refuses(sipho, token.version() + 1, Long.MAX_VALUE));
        assertThrows(IllegalStateException.class, () -> auth.signIn(email, "the password", null));
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, sipho));
        memberships.run();
        assertEquals("INACTIVE", jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, sipho));
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM access_audit_events WHERE target_id = ? AND action = 'MEMBERSHIP_ENDED'", Integer.class, sipho));
    }

    @Test @DisplayName("Explains what somebody can do, and why not when they cannot")
    void explains() {
        AccessExplanation.View no = explanation.explain(z, sipho, "FUEL_READ");
        assertEquals(Boolean.FALSE, no.allowed());
        assertEquals("None of their roles gives it. These do: FUEL DISPATCHER, OWNER", detail(no, AccessExplanation.Question.ASSIGNMENT).replace(", ADMINISTRATOR", "").replace("ADMINISTRATOR, ", ""));
        Assignment a = assignments.give(z, owner, sipho, new Give(fuel, "maternity cover", null, Instant.now().plus(Duration.ofDays(3)), new BigDecimal("5000")));
        AccessExplanation.View yes = explanation.explain(z, sipho, "FUEL_READ");
        assertEquals(Boolean.TRUE, yes.allowed());
        assertEquals(6, yes.checks().size());
        assertTrue(detail(yes, AccessExplanation.Question.ASSIGNMENT).startsWith("FUEL DISPATCHER, given by Owner"));
        assertTrue(detail(yes, AccessExplanation.Question.MODULE_RULE).contains("5000"));
        assertEquals("maternity cover", explanation.explain(z, sipho, null).applications().stream().filter(x -> x.key().equals("fuel")).findFirst().orElseThrow().rights().get(0).because().get(0).reason());
        assignments.take(z, owner, sipho, a.id(), "done");
        assertTrue(detail(explanation.explain(z, sipho, "FUEL_READ"), AccessExplanation.Question.ASSIGNMENT).endsWith("taken away: done"));
        users.setUserStatus(z, sipho, false, owner);
        assertEquals(Boolean.FALSE, explanation.explain(z, sipho, "INVOICE_READ").allowed());
        refused("NOT_FOUND", () -> explanation.explain(z, sipho, "NO_SUCH_THING"));
    }

    private static String detail(AccessExplanation.View v, AccessExplanation.Question q) { return v.checks().stream().filter(c -> c.question() == q).findFirst().orElseThrow().detail(); }

    @Test @DisplayName("The highest approval limit counts, a role without one has none, and no right means nothing")
    void approvalLimits() {
        UUID small = TwoCompanies.role(jdbc, zeta.tenantId(), "SMALL", "INVOICE_APPROVE"), big = TwoCompanies.role(jdbc, zeta.tenantId(), "BIG", "INVOICE_APPROVE");
        assertEquals(BigDecimal.ZERO, limits.of(z, sipho, "INVOICE_APPROVE"));
        assignments.give(z, owner, sipho, new Give(small, "x", null, null, new BigDecimal("1000")));
        refused("ABOVE_APPROVAL_LIMIT", () -> limits.require(z, sipho, "INVOICE_APPROVE", new BigDecimal("1000.01")));
        limits.require(z, sipho, "INVOICE_APPROVE", new BigDecimal("1000.00"));
        Assignment b = assignments.give(z, owner, sipho, new Give(big, "x", null, null, new BigDecimal("5000")));
        limits.require(z, sipho, "INVOICE_APPROVE", new BigDecimal("4000"));
        assignments.change(z, owner, sipho, b.id(), null, null, "trusted");
        assertNull(limits.of(z, sipho, "INVOICE_APPROVE"));
        assertNull(limits.of(z, owner, "INVOICE_APPROVE"));
    }

    @Test @DisplayName("The older way to change a role still works and is recorded with its giver")
    void olderWay() {
        tx.executeWithoutResult(s -> users.updateUser(z, sipho, new UpdateUserRequest(null, null, null, null, null, fuel)));
        List<Assignment> all = assignments.of(z, sipho);
        assertEquals(List.of("FUEL DISPATCHER"), all.stream().filter(a -> a.state() == State.LIVE).map(Assignment::role).toList());
        assertEquals(owner, all.get(0).givenBy());
        assertEquals("Role changed on the Team page", all.get(0).reason());
        assertEquals(List.of("EMPLOYEE"), all.stream().filter(a -> a.state() == State.TAKEN).map(Assignment::role).toList());
    }
}
