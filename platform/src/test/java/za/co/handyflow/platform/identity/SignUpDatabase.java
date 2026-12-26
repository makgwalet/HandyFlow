package za.co.handyflow.platform.identity;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;

/** The settings that each test with a database of its own needs. */
public final class SignUpDatabase {

    private SignUpDatabase() {}

    public static void use(PostgreSQLContainer<?> pg, DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", pg::getJdbcUrl);
        r.add("spring.datasource.username", pg::getUsername);
        r.add("spring.datasource.password", pg::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    /** Billing makes the subscription and switches the modules on a moment after a sign-up, in the background. A test that changes them waits for that first. */
    public static void settled(org.springframework.jdbc.core.JdbcTemplate jdbc, java.util.UUID tenant) {
        for (int i = 0; i < 100 && !Boolean.getBoolean("handyflow.test.no-events"); i++) {
            if (!jdbc.queryForList("SELECT 1 FROM tenant_modules WHERE tenant_id = ? AND module_key = 'invoicing'", Integer.class, tenant).isEmpty()) return;
            try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
        }
    }
}
