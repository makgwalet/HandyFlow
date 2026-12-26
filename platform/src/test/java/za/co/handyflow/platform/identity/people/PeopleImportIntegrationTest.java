package za.co.handyflow.platform.identity.people;

import org.junit.jupiter.api.BeforeEach;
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
import za.co.handyflow.platform.identity.dto.request.RegistrationRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Inviting people from a file against a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class PeopleImportIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired Registration registration;
    @Autowired LegalDocuments legal;
    @Autowired PeopleImports imports;
    @Autowired PeopleImportWorker worker;

    String word;
    AuthResponse me;

    @BeforeEach void aCompanyWithRoom() {
        word = "p" + UUID.randomUUID().toString().substring(0, 8);
        me = company(word);
        plan("ENTERPRISE");
        jdbc.update("UPDATE users SET email_verified = TRUE WHERE id = ?", me.userId());
    }

    private AuthResponse company(String name) {
        AuthResponse s = registration.register(new RegistrationRequest("Thandi Mokoena", name + "@example.com", "a long password", name, null, "OTHER", "51-250", List.of(), legal.current().stream().map(LegalDocuments.Document::id).toList(), null, null), null).session();
        SignUpDatabase.settled(jdbc, s.tenantId());
        jdbc.update("INSERT INTO subscriptions (tenant_id, plan_id, status, current_period_end) SELECT ?, id, 'ACTIVE', NOW() + interval '30 days' FROM plans WHERE name = 'ESSENTIAL' AND NOT EXISTS (SELECT 1 FROM subscriptions WHERE tenant_id = ?)", s.tenantId(), s.tenantId());
        return s;
    }

    /** ENTERPRISE has no limit on people, ESSENTIAL has room for five. The rows in one file go by the tier. */
    private void plan(String plan) {
        jdbc.update("UPDATE subscriptions SET plan_id = (SELECT id FROM plans WHERE name = ?) WHERE tenant_id = ?", plan, me.tenantId());
        tier("ENTERPRISE".equals(plan) ? "BUSINESS" : null);
    }

    private void tier(String tier) {
        jdbc.update("UPDATE tenants SET usage_tier = ? WHERE id = ?", tier, me.tenantId());
        za.co.handyflow.platform.shared.EntitlementChanges.of(me.tenantId());
    }

    private static final String HEAD = "email,first_name,last_name,job_title,department,role\n";

    private PeopleImports.Job check(String lines) { return imports.check(me.tenantId(), me.userId(), me.permissions(), "people.csv", (HEAD + lines).getBytes(StandardCharsets.UTF_8)); }

    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    private int invitations() { return jdbc.queryForObject("SELECT count(*)::int FROM user_invitations WHERE tenant_id = ?", Integer.class, me.tenantId()); }

    @Test @DisplayName("1 000 people of whom 20 have an error: the 980 others are invited, each once, although it is interrupted")
    void aThousandPeople() {
        StringBuilder file = new StringBuilder();
        for (int i = 1; i <= 1000; i++) {
            String mail = "u" + i + word + "@example.com", first = "First" + i, last = "Last" + i, role = i % 2 == 0 ? "ADMINISTRATOR" : "";
            if (i % 200 == 0) mail = "not an address";              // 5
            else if (i % 200 == 50) mail = "u1" + word + "@example.com";   // 5: the same as line 2
            else if (i % 200 == 100) last = "";                    // 5
            else if (i % 200 == 150) role = "Astronaut";           // 5
            file.append(String.join(",", mail, first, last, "Driver", "Depot", role)).append('\n');
        }
        PeopleImports.Job job = check(file.toString());
        assertEquals(List.of(1000, 980, 20, 0), List.of(job.rows(), job.ready(), job.errors(), job.invited()));
        assertEquals("CHECKED", job.status());
        assertEquals(0, invitations());   // checking invites nobody
        assertEquals(20, job.problems().size());
        assertEquals(new PeopleImports.Problem(51, "u1" + word + "@example.com", "The same address is on line 2."), job.problems().get(0));
        assertEquals("The last name is missing.", job.problems().get(1).problem());
        assertEquals("There is no role called \"Astronaut\".", job.problems().get(2).problem());
        assertEquals("This is not an email address.", job.problems().get(3).problem());
        assertEquals(21L, imports.problemsCsv(me.tenantId(), job.id()).lines().count());

        assertEquals("QUEUED", imports.start(me.tenantId(), me.userId(), job.id()).status());
        refused("ALREADY_STARTED", () -> imports.start(me.tenantId(), me.userId(), job.id()));
        worker.run();
        assertEquals(PeopleImportWorker.AT_ONCE, imports.get(me.tenantId(), job.id()).invited());
        assertEquals("RUNNING", imports.get(me.tenantId(), job.id()).status());
        for (int i = 0; i < 40; i++) worker.run();   // one more than it needs
        PeopleImports.Job done = imports.get(me.tenantId(), job.id());
        assertEquals("DONE", done.status());
        assertEquals(List.of(980, 0, 0, 20), List.of(done.invited(), done.failed(), done.ready(), done.errors()));
        assertEquals(980, invitations());
        assertEquals(980, jdbc.queryForObject("SELECT count(DISTINCT email)::int FROM user_invitations WHERE tenant_id = ? AND status = 'PENDING' AND invited_by = ?", Integer.class, me.tenantId(), me.userId()));
    }

    @Test @DisplayName("Who is there already, or was invited, is not invited again")
    void known() {
        PeopleImports.Job job = check(word + "@example.com,Thandi,Mokoena\n" + PeopleCsv.EXAMPLE + ",A,B\nnew" + word + "@example.com,A,B\n");
        assertEquals(List.of("This person already works in HandyFlow for your company.", "This is the example line of the template."), job.problems().stream().map(PeopleImports.Problem::problem).toList());
        imports.start(me.tenantId(), me.userId(), job.id());
        worker.run();
        assertEquals("This person was already invited.", check("new" + word + "@example.com,A,B\n").problems().get(0).problem());
    }

    @Test @DisplayName("Nobody gives a role with more access than they have")
    void ceiling() {
        PeopleImports.Job job = imports.check(me.tenantId(), me.userId(), java.util.Set.of("USER_INVITE"), "p.csv", (HEAD + "a" + word + "@example.com,A,B,,,administrator\n").getBytes(StandardCharsets.UTF_8));
        assertTrue(job.problems().get(0).problem().contains("access that you do not have"));
    }

    @Test @DisplayName("Rows in one file by plan, and people by the seats of the plan")
    void limits() {
        assertEquals(1000, imports.mostRows(me.tenantId()));
        tier("GROWTH");
        assertEquals(250, imports.mostRows(me.tenantId()));
        plan("ESSENTIAL");
        assertEquals(50, imports.mostRows(me.tenantId()));   // no tier yet, as in a trial
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 51; i++) many.append("x").append(i).append(word).append("@example.com,A,B\n");
        refused("LIMIT_REACHED", () -> check(many.toString()));
        PeopleImports.Job job = check(many.substring(0, many.indexOf("x5" + word)));   // five people, and room for four beside the owner
        assertEquals(Integer.valueOf(4), job.seatsLeft());
        refused("LIMIT_REACHED", () -> imports.start(me.tenantId(), me.userId(), job.id()));
        plan("ENTERPRISE");
        assertNull(imports.get(me.tenantId(), job.id()).seatsLeft());
        imports.start(me.tenantId(), me.userId(), job.id());

        plan("ESSENTIAL");   // it became smaller while the import waited
        worker.run();
        PeopleImports.Job stopped = imports.get(me.tenantId(), job.id());
        assertEquals("STOPPED", stopped.status());
        assertEquals(List.of(4, 1), List.of(stopped.invited(), stopped.ready()));
        plan("ENTERPRISE");
        imports.start(me.tenantId(), me.userId(), job.id());
        worker.run();
        assertEquals(5, invitations());
    }

    @Test @DisplayName("It stops when the person who started it may no longer invite, and never starts for an unverified address")
    void rights() {
        PeopleImports.Job job = check("a" + word + "@example.com,A,B\n");
        jdbc.update("UPDATE users SET email_verified = FALSE WHERE id = ?", me.userId());
        refused("EMAIL_NOT_VERIFIED", () -> imports.start(me.tenantId(), me.userId(), job.id()));
        jdbc.update("UPDATE users SET email_verified = TRUE WHERE id = ?", me.userId());
        imports.start(me.tenantId(), me.userId(), job.id());
        jdbc.update("DELETE FROM role_permissions WHERE role_id IN (SELECT role_id FROM user_roles WHERE user_id = ?) AND permission_id = (SELECT id FROM permissions WHERE name = 'USER_INVITE')", me.userId());
        worker.run();
        assertEquals("STOPPED", imports.get(me.tenantId(), job.id()).status());
        assertEquals(0, invitations());
    }

    @Test @DisplayName("Another company's import is not there")
    void anotherCompany() {
        PeopleImports.Job job = check("a" + word + "@example.com,A,B\n");
        UUID other = company("o" + word).tenantId();
        refused("NOT_FOUND", () -> imports.get(other, job.id()));
        refused("NOT_FOUND", () -> imports.problemsCsv(other, job.id()));
        refused("NOT_FOUND", () -> imports.start(other, me.userId(), job.id()));
        assertEquals(List.of(), imports.recent(other));
    }
}
