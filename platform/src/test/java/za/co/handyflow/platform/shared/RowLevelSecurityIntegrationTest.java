package za.co.handyflow.platform.shared;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Row-level security as the application meets it: through {@link TenantSessionDataSource}, with a database user that is not a superuser. */
@Testcontainers(disabledWithoutDocker = true)
class RowLevelSecurityIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
    private static DriverManagerDataSource owner;
    private static TenantSessionDataSource app;

    @BeforeAll static void migrate() throws SQLException {
        Flyway.configure().dataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword()).locations("classpath:db/migration").outOfOrder(true)
                .configuration(java.util.Map.of("flyway.postgresql.transactional.lock", "false"))   // or V1521 waits for ever
                .initSql("SET app.rls_bypass = 'on'").load().migrate();
        owner = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        run("CREATE ROLE handyflow_app LOGIN NOSUPERUSER NOBYPASSRLS PASSWORD 'app'; GRANT USAGE ON SCHEMA public TO handyflow_app; "
                + "GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO handyflow_app");
        for (UUID t : List.of(A, B)) run("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES ('" + t + "', '" + t + "', 'T', '" + t + "', '" + t + "@example.com', 'ACTIVE')");
        run("INSERT INTO task_boards (id, tenant_id, name) SELECT gen_random_uuid(), t::uuid, 'Board' FROM unnest(ARRAY['" + A + "', '" + A + "', '" + B + "']) t");
        app = new TenantSessionDataSource(new DriverManagerDataSource(PG.getJdbcUrl(), "handyflow_app", "app"));
    }

    @BeforeEach void start() throws SQLException {
        RlsFindings.reset();
        run("DELETE FROM hf_rls_findings; DELETE FROM hf_rls_app");
        mode("OFF");
        mode("REPORT");
    }

    @AfterEach void done() { TenantContext.clear(); TenantSession.clear(); }

    // ── coverage ──────────────────────────────────────────────────────────────

    @Test void everyTableWithACompanyIsCovered() throws SQLException {
        assertEquals("0", one("SELECT count(*) FROM hf_rls_coverage WHERE NOT covered"));
        assertTrue(Integer.parseInt(one("SELECT count(*) FROM hf_rls_coverage WHERE has_tenant_id")) > 1_900);
    }

    @Test void aTableMadeByALaterMigrationIsCoveredToo() throws SQLException {
        run("CREATE TABLE task_future (id INT, tenant_id UUID)");
        try {
            assertEquals("1", one("SELECT hf_rls_apply_all()"));
            assertEquals("tasks t", one("SELECT module || ' ' || left(covered::text, 1) FROM hf_rls_coverage WHERE table_name = 'task_future'"));
        } finally { run("DROP TABLE task_future; SELECT hf_rls_apply_all()"); }
    }

    // ── the four modes ────────────────────────────────────────────────────────

    @Test void reportShowsEverythingAndNotesWhatItWouldHide() throws SQLException {
        assertEquals("3", as(A, "SELECT count(*) FROM task_boards"));
        assertEquals("3", as(null, "SELECT count(*) FROM task_boards"));
        assertEquals("2", as(A, "SELECT count(*) FROM task_boards WHERE tenant_id = '" + A + "'"));   // filtered as it should be: nothing to note
        assertEquals(List.of("NO_COMPANY task_boards 1", "OTHER_COMPANY task_boards 1"), findings());
    }

    @Test void onHidesOtherCompaniesAlsoWhenTheQueryForgetsToAsk() throws SQLException {
        mode("ON");
        assertEquals("2", as(A, "SELECT count(*) FROM task_boards"));
        assertEquals("1", as(B, "SELECT count(*) FROM task_boards"));
        assertEquals("0", as(A, "WITH u AS (UPDATE task_boards SET name = 'Mine' WHERE tenant_id = '" + B + "' RETURNING 1) SELECT count(*) FROM u"));
        assertThrows(SQLException.class, () -> as(A, "INSERT INTO task_boards (id, tenant_id, name) VALUES (gen_random_uuid(), '" + B + "', 'x') RETURNING 1"));
        assertEquals("3", as(null, "SELECT count(*) FROM task_boards"), "work without a company still runs in ON");
        assertEquals(List.of("NO_COMPANY task_boards 1"), findings());
    }

    @Test void strictShowsNothingWithoutACompany() throws SQLException {
        mode("STRICT");
        assertEquals("0", as(null, "SELECT count(*) FROM task_boards"));
        assertEquals("2", as(A, "SELECT count(*) FROM task_boards"));
        assertThrows(SQLException.class, () -> as(null, "INSERT INTO task_boards (id, tenant_id, name) VALUES (gen_random_uuid(), '" + B + "', 'x') RETURNING 1"));
    }

    @Test void offCanBeSetAtOnceWithAPlainUpdate() throws SQLException {
        mode("STRICT");
        run("UPDATE hf_rls_modules SET mode = 'OFF' WHERE module = 'tasks'");
        assertEquals("3", as(null, "SELECT count(*) FROM task_boards"));
    }

    @Test void aTableThatFindsTheCompanyOpensForReadingOnly() throws SQLException {
        run("SELECT hf_rls_set_mode('identity', 'STRICT', true)");
        try {
            assertEquals("1", as(null, "SELECT count(*) FROM tenants WHERE slug = '" + A + "'"));
            assertThrows(SQLException.class, () -> as(null, "UPDATE tenants SET name = 'x' WHERE slug = '" + A + "' RETURNING 1"));
            assertEquals("1", as(A, "SELECT count(*) FROM tenants"), "with a company it is as closed as any other table");
        } finally { run("SELECT hf_rls_set_mode('identity', 'REPORT', true)"); }
    }

    // ── who the connection works for ──────────────────────────────────────────

    @Test void aNamedJobSeesEveryoneUntilItChoosesACompany() throws SQLException {
        mode("STRICT");
        List<String> seen = new ArrayList<>();
        TenantSession.system("test-job", () -> {
            seen.add(quiet("SELECT count(*) FROM task_boards"));
            TenantSession.company(A, () -> seen.add(quiet("SELECT count(*) FROM task_boards")));
            TenantContext.setTenantId(B.toString());
            seen.add(quiet("SELECT count(*) FROM task_boards"));
            TenantContext.clear();
            seen.add(quiet("SELECT count(*) FROM task_boards"));
        });
        assertEquals(List.of("3", "2", "1", "3"), seen);
        assertEquals("0", quiet("SELECT count(*) FROM task_boards"), "and nobody after it");
    }

    @Test void aSignedInPersonCannotEnterAnotherCompany() {
        TenantContext.setTenantId(A.toString());
        assertThrows(IllegalStateException.class, () -> TenantSession.enter(B));
        assertThrows(IllegalStateException.class, () -> TenantSession.company(B, () -> null));
        TenantSession.enter(A);
        TenantContext.clear();
        TenantSession.clear();
        TenantSession.enter(B);   // a request without a sign-in that found its company from a link
        assertEquals(B.toString(), TenantSession.current().tenantId());
    }

    @Test void aRunningTransactionHearsWhichCompanyWasFound() throws SQLException {
        mode("STRICT");
        TenantSession.use(app);
        try {
            JdbcTemplate jdbc = new JdbcTemplate(app);
            new TransactionTemplate(new DataSourceTransactionManager(app)).executeWithoutResult(tx -> {
                assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM task_boards", Integer.class));
                TenantSession.enter(A);
                assertEquals(2, jdbc.queryForObject("SELECT count(*)::int FROM task_boards", Integer.class));
            });
        } finally { TenantSession.use(null); }
    }

    // ── moving a module on ────────────────────────────────────────────────────

    @Test void aModuleOnlyMovesOnWhenNothingWouldBreak() throws SQLException {
        refused("ON", "has not reported");
        run("INSERT INTO hf_rls_app (role_name, ignores_rls, tells) VALUES ('handyflow_app', true, true)");
        refused("ON", "ignores row-level security");
        run("UPDATE hf_rls_app SET ignores_rls = false");
        refused("ON", "seven days");
        run("UPDATE hf_rls_modules SET changed_at = now() - interval '8 days'");
        refused("STRICT", "REPORT to ON to STRICT");
        run("INSERT INTO hf_rls_findings (kind, table_name, caller) VALUES ('OTHER_COMPANY', 'task_boards', 'X.y'), ('NO_COMPANY', 'task_boards', 'Job.z')");
        refused("ON", "task_boards by X.y");
        run("UPDATE hf_rls_findings SET last_at = now() - interval '8 days' WHERE kind = 'OTHER_COMPANY'");
        assertEquals("tasks: REPORT -> ON", one("SELECT hf_rls_set_mode('tasks', 'ON')"));
        run("UPDATE hf_rls_modules SET changed_at = now() - interval '8 days'");
        refused("STRICT", "task_boards by Job.z");
        run("DELETE FROM hf_rls_findings");
        assertEquals("tasks: ON -> STRICT", one("SELECT hf_rls_set_mode('tasks', 'STRICT')"));
        assertEquals("tasks: STRICT -> ON", one("SELECT hf_rls_set_mode('tasks', 'ON')"), "back again at once");
    }

    @Test void theApplicationCannotLoosenItsOwnRules() throws SQLException {
        run("REVOKE INSERT, UPDATE, DELETE ON hf_rls_modules, hf_rls_tables, hf_rls_config FROM handyflow_app");
        assertThrows(SQLException.class, () -> as(A, "UPDATE hf_rls_modules SET mode = 'OFF' RETURNING 1"));
        assertThrows(SQLException.class, () -> as(A, "SELECT hf_rls_put('task_boards')::text"));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static void refused(String mode, String why) {
        SQLException e = assertThrows(SQLException.class, () -> one("SELECT hf_rls_set_mode('tasks', '" + mode + "')"));
        assertTrue(e.getMessage().contains(why), e.getMessage());
    }

    private static void mode(String m) throws SQLException { run("SELECT hf_rls_set_mode('tasks', '" + m + "', true)"); }

    /** One connection for each call, and one more afterwards, because what a connection noted is read when it is told its next company. */
    private static String as(UUID company, String sql) throws SQLException {
        if (company == null) TenantContext.clear(); else TenantContext.setTenantId(company.toString());
        try { return first(app.getConnection(), sql); } finally { TenantContext.clear(); }
    }

    private static String quiet(String sql) {
        try { return first(app.getConnection(), sql); } catch (SQLException e) { throw new IllegalStateException(e); }
    }

    private static String first(Connection open, String sql) throws SQLException {
        try (Connection c = open; Statement s = c.createStatement()) {
            String answer;
            try (ResultSet r = s.executeQuery(sql)) { r.next(); answer = r.getString(1); }
            TenantSessionDataSource.tell(c, TenantSession.current(), "next");
            return answer;
        }
    }

    private static List<String> findings() {
        return RlsFindings.seen().entrySet().stream().map(e -> e.getKey().kind() + " " + e.getKey().table() + " " + e.getValue().sum()).sorted().toList();
    }

    private static String one(String sql) throws SQLException {
        try (Connection c = owner.getConnection(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) { r.next(); return r.getString(1); }
    }

    private static void run(String sql) throws SQLException {
        try (Connection c = owner.getConnection(); Statement s = c.createStatement()) { s.execute(sql); }
    }
}
