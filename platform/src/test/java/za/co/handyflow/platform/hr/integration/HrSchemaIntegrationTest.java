package za.co.handyflow.platform.hr.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static za.co.handyflow.platform.supplychain.integration.ScmIntegrationSupport.insert;
import static za.co.handyflow.platform.supplychain.integration.ScmIntegrationSupport.row;

/**
 * The HR rules the database itself enforces, against a real Postgres with every migration applied: the parental leave pool
 * limits and its locked history (V1468), the sign-in pause table (V1467), the payslip UIF base column (V1465), and that the
 * pool migration can be run twice. No Spring context: only Flyway and JDBC. Needs Docker; skipped, not failed, without it.
 */
@Testcontainers(disabledWithoutDocker = true)
class HrSchemaIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");
    static DriverManagerDataSource ds;
    static JdbcTemplate jdbc;
    static final UUID TENANT = UUID.randomUUID();
    static final UUID POOL = UUID.randomUUID();

    @BeforeAll
    static void migrate() {
        ds = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").configuration(java.util.Map.of("flyway.postgresql.transactional.lock", "false")).load().migrate();
        jdbc = new JdbcTemplate(ds);
    }

    @BeforeEach
    void clean() {
        jdbc.execute("ALTER TABLE hr_parental_pool_history DISABLE TRIGGER trg_hr_parental_pool_history_locked");
        jdbc.update("DELETE FROM hr_parental_pool_history");
        jdbc.execute("ALTER TABLE hr_parental_pool_history ENABLE TRIGGER trg_hr_parental_pool_history_locked");
        jdbc.update("DELETE FROM hr_parental_pool_members");
        jdbc.update("DELETE FROM hr_parental_pools");
        jdbc.update("DELETE FROM login_lockouts");
        insert(jdbc, "hr_parental_pools", row("id", POOL, "tenant_id", TENANT, "label", "Dube family", "total_days", new BigDecimal("100")));
    }

    /** The SQLSTATE of the first failure, or null when the statement went through. */
    private static String refusedWith(Runnable r) {
        try { r.run(); return null; }
        catch (RuntimeException e) {
            for (Throwable t = e; t != null; t = t.getCause()) if (t instanceof SQLException s) return s.getSQLState();
            return "unknown";
        }
    }

    private static final String CHECK_VIOLATION = "23514";

    @Test void thePoolMigrationCanBeRunTwice() throws Exception {
        // Run as one simple statement so the function body's own semicolons (dollar-quoted) are left to Postgres.
        String script = Files.readString(Path.of("src/main/resources/db/migration/V1468__hr_parental_pools.sql"));
        try (var con = ds.getConnection(); var st = con.createStatement()) { st.execute(script); }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM hr_parental_pools", Integer.class)).isEqualTo(1);
    }

    @Test void aPoolNeedsALabelAndADayCountBetweenZeroAndAYear() {
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pools", row("tenant_id", TENANT, "label", "  ", "total_days", new BigDecimal("5"))))).isEqualTo(CHECK_VIOLATION);
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pools", row("tenant_id", TENANT, "label", "A", "total_days", BigDecimal.ZERO)))).isEqualTo(CHECK_VIOLATION);
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pools", row("tenant_id", TENANT, "label", "A", "total_days", new BigDecimal("366"))))).isEqualTo(CHECK_VIOLATION);
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pools", row("tenant_id", TENANT, "label", "A", "total_days", new BigDecimal("365"))))).isNull();
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pools", row("tenant_id", TENANT, "label", "A", "total_days", new BigDecimal("5"), "status", "OPEN")))).isEqualTo(CHECK_VIOLATION);
    }

    @Test void aShareCannotHaveMoreOnTheBalanceThanItWasGiven() {
        UUID emp = UUID.randomUUID();
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pool_members", row("pool_id", POOL, "tenant_id", TENANT, "employee_id", emp, "allocated_days", new BigDecimal("10"), "applied_days", new BigDecimal("11"))))).isEqualTo(CHECK_VIOLATION);
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pool_members", row("pool_id", POOL, "tenant_id", TENANT, "employee_id", emp, "allocated_days", new BigDecimal("10"), "applied_days", new BigDecimal("10"))))).isNull();
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pool_members", row("pool_id", POOL, "tenant_id", TENANT, "employee_id", emp, "allocated_days", BigDecimal.ONE, "applied_days", BigDecimal.ZERO)))).as("one share per person per pool").isEqualTo("23505");
    }

    @Test void theHistoryNeedsAReasonAndCanNeverBeChangedOrDeleted() {
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pool_history", row("tenant_id", TENANT, "pool_id", POOL, "action", "CREATED", "detail", "d", "reason", "abcd")))).isEqualTo(CHECK_VIOLATION);
        assertThat(refusedWith(() -> insert(jdbc, "hr_parental_pool_history", row("tenant_id", TENANT, "pool_id", POOL, "action", "CREATED", "detail", "d", "reason", "Agreed with both")))).isNull();
        assertThat(refusedWith(() -> jdbc.update("UPDATE hr_parental_pool_history SET reason = 'changed afterwards'"))).isEqualTo(CHECK_VIOLATION);
        assertThat(refusedWith(() -> jdbc.update("DELETE FROM hr_parental_pool_history"))).isEqualTo(CHECK_VIOLATION);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM hr_parental_pool_history", Integer.class)).isEqualTo(1);
    }

    @Test void theSignInPauseHoldsOneRowPerCompanyAndAddressAndNoNegativeCounts() {
        String key = "someone@example.test";
        insert(jdbc, "login_lockouts", row("tenant_id", TENANT, "email_key", key, "failed_count", 1));
        assertThat(refusedWith(() -> insert(jdbc, "login_lockouts", row("tenant_id", TENANT, "email_key", key, "failed_count", 2)))).isEqualTo("23505");
        assertThat(refusedWith(() -> insert(jdbc, "login_lockouts", row("tenant_id", UUID.randomUUID(), "email_key", key, "failed_count", 1)))).as("another company, same address").isNull();
        assertThat(refusedWith(() -> insert(jdbc, "login_lockouts", row("tenant_id", TENANT, "email_key", "b@example.test", "failed_count", -1)))).isEqualTo(CHECK_VIOLATION);
    }

    @Test void thePayslipKeepsItsUifBase() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = 'hr_payslips' AND column_name = 'uif_base'", Integer.class)).isEqualTo(1);
    }
}
