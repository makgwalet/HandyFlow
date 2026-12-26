package za.co.handyflow.platform.billing.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V1523 on a database that already has companies: nobody loses a module, nothing extra is given, and nothing new is invoiced.
 * Needs Docker; skipped without it. NOT RUN where it was written: run it with `mvn -Dtest=AccessMigrationIntegrationTest test`.
 */
@Testcontainers(disabledWithoutDocker = true)
class AccessMigrationIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private JdbcTemplate jdbc;

    private void migrateTo(String version) {
        Flyway.configure().dataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword()).locations("classpath:db/migration")
                .configuration(Map.of("flyway.postgresql.transactional.lock", "false")).target(version).load().migrate();
    }

    private UUID company(String plan, String status) {
        UUID id = UUID.randomUUID();
        String slug = "t" + id.toString().substring(0, 8);
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email) VALUES (?, ?, 'Zeta', ?, ?)", id, id, slug, slug + "@example.com");
        jdbc.update("INSERT INTO subscriptions (tenant_id, plan_id, status, current_period_end) SELECT ?, id, ?, NOW() FROM plans WHERE name = ?", id, status, plan);
        return id;
    }

    private List<String> rows(UUID id) {
        return jdbc.queryForList("SELECT module_key || ' ' || status || ' ' || legacy_access FROM tenant_modules WHERE tenant_id = ? ORDER BY 1", String.class, id);
    }

    @Test void oldAccessIsKeptAndMarked() {
        jdbc = new JdbcTemplate(new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword()));
        migrateTo("1522");
        UUID essential = company("ESSENTIAL", "ACTIVE"), professional = company("PROFESSIONAL", "ACTIVE"), gone = company("ESSENTIAL", "CANCELLED"), enterprise = company("ENTERPRISE", "SUSPENDED");
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status) VALUES (?, 'bookings', 'ACTIVE'), (?, 'events', 'SUSPENDED')", essential, essential);
        jdbc.update("INSERT INTO module_subscriptions (tenant_id, module_key, status, price_cents) VALUES (?, 'fleet', 'ACTIVE', 0), (?, 'fuel', 'CANCELLED', 0)", professional, professional);

        migrateTo("1523");

        assertThat(rows(essential)).containsExactly("bookings ACTIVE false", "events SUSPENDED true", "expenses LEGACY true");
        assertThat(rows(professional)).containsExactly("fleet LEGACY true");
        assertThat(rows(gone)).isEmpty();
        assertThat(rows(enterprise)).hasSize(jdbc.queryForObject("SELECT count(*) FROM module_catalogue WHERE key NOT IN ('crm', 'invoicing', 'catalogue')", Integer.class));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tenant_modules WHERE status = 'ACTIVE' AND legacy_access", Integer.class)).isZero();
    }
}
