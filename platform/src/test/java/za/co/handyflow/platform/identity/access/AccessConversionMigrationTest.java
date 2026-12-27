package za.co.handyflow.platform.identity.access;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** V1528 to V1531 on companies that existed before: nobody gains or loses one right, and what is not safe stops everything. Needs Docker; skipped without it. */
@Testcontainers(disabledWithoutDocker = true)
class AccessConversionMigrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    static int n;
    DriverManagerDataSource db;
    JdbcTemplate jdbc;

    /** A database of its own, at the version before, with the companies in it. */
    @BeforeEach void before() throws Exception {
        String name = "conversion" + ++n;
        new JdbcTemplate(new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword())).execute("CREATE DATABASE " + name);
        db = new DriverManagerDataSource(PG.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + name + "$1"), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(db);
        to("1527");
        try (var c = db.getConnection()) { ScriptUtils.executeSqlScript(c, new ClassPathResource("iam/before-v1528.sql")); }
    }

    private void to(String version) { Flyway.configure().dataSource(db).locations("classpath:db/migration").configuration(java.util.Map.of("flyway.postgresql.transactional.lock", "false")).target(version).load().migrate(); }

    private Map<String, TreeSet<String>> rights() {
        Map<String, TreeSet<String>> out = new TreeMap<>();
        jdbc.query("SELECT t.slug || ' ' || u.email, p.name FROM users u JOIN tenants t ON t.id = u.tenant_id LEFT JOIN user_roles ur ON ur.user_id = u.id LEFT JOIN role_permissions rp ON rp.role_id = ur.role_id LEFT JOIN permissions p ON p.id = rp.permission_id",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> { var s = out.computeIfAbsent(rs.getString(1), k -> new TreeSet<>()); if (rs.getString(2) != null) s.add(rs.getString(2)); });
        return out;
    }

    private String roles(String company, String email) {
        return jdbc.queryForObject("SELECT string_agg(r.name, '+' ORDER BY r.name) FROM users u JOIN tenants t ON t.id = u.tenant_id JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id WHERE t.slug = ? AND u.email = ?", String.class, company, email);
    }

    @Test @DisplayName("Every person has exactly the rights they had, and the proof is kept")
    void sameRights() {
        var before = rights();
        assertTrue(before.values().stream().anyMatch(s -> s.size() > 500));
        to("1530");
        assertEquals(before, rights());
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM access_conversion_checks WHERE lost <> '{}' OR gained <> '{}'", Integer.class));
        assertEquals(2 * before.size(), jdbc.queryForObject("SELECT count(*)::int FROM access_conversion_checks", Integer.class));
    }

    @Test @DisplayName("The active ADMIN who joined first is the Owner; the others are administrators and keep the rest in a second role")
    void owners() {
        to("1530");
        assertEquals("OWNER", roles("q1", "Same@x.co"));
        assertEquals("OWNER", roles("q2", "same@x.co"));
        assertEquals("ADMINISTRATOR+BEFORE THE SPLIT+EMPLOYEE", roles("q2", "two@x.co"));
        assertEquals("ADMINISTRATOR+BEFORE THE SPLIT", roles("q2", "old@x.co"));
        assertEquals("EMPLOYEE+OWNER (YOUR ROLE)", roles("q2", "e@x.co"));
        assertEquals("ADMINISTRATOR", jdbc.queryForObject("SELECT r.name FROM user_invitations i JOIN roles r ON r.id = i.role_id", String.class));
    }

    @Test @DisplayName("An account for each confirmed address, linked only where the password was already the same")
    void accounts() {
        to("1528");
        assertEquals(4, jdbc.queryForObject("SELECT count(*)::int FROM accounts", Integer.class));
        assertEquals(2, jdbc.queryForObject("SELECT count(*)::int FROM users u JOIN accounts a ON a.id = u.account_id WHERE a.email = 'same@x.co'", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM users WHERE account_id IS NOT NULL AND NOT email_verified", Integer.class));
    }

    @Test @DisplayName("A company with people but no active ADMIN stops it, by name, and nothing has changed")
    void noOwner() {
        jdbc.update("UPDATE users SET status = 'INACTIVE' WHERE email = 'same@x.co' AND tenant_id = (SELECT id FROM tenants WHERE slug = 'q3')");
        var before = rights();
        assertTrue(assertThrows(FlywayException.class, () -> to("1530")).getMessage().contains("no active ADMIN in q3"));
        assertEquals(before, rights());
        assertEquals(1, jdbc.queryForObject("SELECT count(DISTINCT name)::int FROM roles WHERE name = 'ADMIN'", Integer.class));
    }

    @Test @DisplayName("V1531 fills the tree from the four tables, one unit for one name, and limits nobody")
    void tree() {
        java.util.UUID t = jdbc.queryForObject("SELECT id FROM tenants WHERE slug = 'q2'", java.util.UUID.class);
        jdbc.update("INSERT INTO security_branches (tenant_id, name) VALUES (?, 'Durban ')", t);
        jdbc.update("INSERT INTO inv_branch (id, tenant_id, code, name) VALUES (gen_random_uuid(), ?, 'DBN', 'DURBAN')", t);
        jdbc.update("INSERT INTO acc_branches (id, tenant_id, name, code) VALUES (gen_random_uuid(), ?, 'Durban', 'D')", t);
        jdbc.update("INSERT INTO fuel_depots (id, tenant_id, name, code) VALUES (gen_random_uuid(), ?, 'Durban', 'D1')", t);
        var before = rights();
        to("1531");
        assertEquals(before, rights());
        assertEquals("BRANCH 3,SITE 1", jdbc.queryForObject("SELECT string_agg(type || ' ' || n, ',' ORDER BY type) FROM (SELECT o.type, count(*) n FROM org_units o JOIN org_unit_sources s ON s.org_unit_id = o.id WHERE o.tenant_id = ? GROUP BY o.id, o.type) x", String.class, t));
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM role_assignments WHERE scope <> 'ALL'", Integer.class));
    }
}
