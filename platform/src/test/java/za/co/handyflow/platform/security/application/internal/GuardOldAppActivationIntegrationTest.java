package za.co.handyflow.platform.security.application.internal;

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
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The time in which app versions that send the code alone are still let in (app.security.guard-activation.old-app-until). */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class GuardOldAppActivationIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("app.security.guard-activation.old-app-until", () -> "2099-12-31");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired GuardAuthService auth;

    record Person(UUID id, String phone, String employeeCode) {}

    UUID t, supervisor;
    Person thabo, lerato;

    @BeforeEach void aCompany() {
        t = company();
        supervisor = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, status) VALUES (?, ?, ?, '!', 'Sue', 'Pervisor', 'ACTIVE')", supervisor, t, supervisor + "@example.com");
        thabo = guard(t, "Thabo", phone());
        lerato = guard(t, "Lerato", phone());
    }

    private UUID company() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Zeta', ?, ?, 'ACTIVE')", id, id, "g" + id, id + "@example.com");
        return id;
    }

    private static String phone() { return "08" + (10_000_000 + new java.util.Random().nextInt(89_999_999)); }

    private Person guard(UUID company, String name, String phone) {
        UUID id = UUID.randomUUID();
        String employee = "E" + id.toString().substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO security_guards (id, tenant_id, first_name, last_name, phone, employee_code, registered_device_id) VALUES (?, ?, ?, 'M', ?, ?, ?)", id, company, name, phone, employee, "old-" + id);
        jdbc.update("INSERT INTO security_devices (id, tenant_id, guard_id, device_hardware_id, device_type, status) VALUES (gen_random_uuid(), ?, ?, ?, 'PERSONAL_GUARD_DEVICE', 'ACTIVE')", company, id, "old-" + id);
        return new Person(id, phone, employee);
    }

    private String codeFor(Person guard) { return codeFor(t, guard); }
    private String codeFor(UUID company, Person guard) { return auth.initiateDeviceReplacement(TenantId.of(company), guard.id(), supervisor).code(); }
    private void activate(String code, String who) { auth.activateDeviceReplacement(code, who, "new-" + UUID.randomUUID(), "Samsung A05"); }

    @Test @DisplayName("Until the agreed day an old app may send the code alone; two guards with the same code get neither")
    void codeAlone() {
        activate(codeFor(thabo), null);
        assertTrue(jdbc.queryForObject("SELECT registered_device_id FROM security_guards WHERE id = ?", String.class, thabo.id()).startsWith("new-"));
        String code = codeFor(thabo);
        codeFor(lerato);
        jdbc.update("UPDATE guard_device_activation_codes SET code = ? WHERE guard_id = ? AND used_at IS NULL", code, lerato.id());
        assertEquals("ACTIVATION_REFUSED", assertThrows(HandyFlowException.class, () -> activate(code, null)).getErrorCode());
        activate(code, lerato.phone());   // with the name there is no doubt
    }

    @Test @DisplayName("A new app that sends the guard is held to it, also in that time")
    void newApp() {
        String code = codeFor(thabo);
        assertEquals("ACTIVATION_REFUSED", assertThrows(HandyFlowException.class, () -> activate(code, lerato.phone())).getErrorCode());
    }
}
