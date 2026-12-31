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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/** A new phone for a guard: the code works only for the guard it was issued for, five tries at most, and every refusal says the same. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class GuardDeviceActivationIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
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
    private static String other(String code) { return code.equals("000000") ? "000001" : "000000"; }
    private void activate(String code, String who) { auth.activateDeviceReplacement(code, who, "new-" + UUID.randomUUID(), "Samsung A05"); }
    private String refusal(String code, String who) {
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> activate(code, who));
        return e.getErrorCode() + " " + e.getStatus() + " " + e.getMessage();
    }
    private String device(Person g) { return jdbc.queryForObject("SELECT registered_device_id FROM security_guards WHERE id = ?", String.class, g.id()); }
    private int failures(Person g) { return jdbc.queryForObject("SELECT COALESCE(max(failed_attempts), 0) FROM guard_device_activation_codes WHERE guard_id = ? AND expires_at > now()", Integer.class, g.id()); }
    private int told(String type) { return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE tenant_id = ? AND recipient_user_id = ? AND type = ?", Integer.class, t, supervisor, type); }

    @Test @DisplayName("The right code with the guard's phone, or employee code in any letters: the new phone is active, the old one closed, the supervisor told")
    void works() {
        for (String who : List.of(thabo.phone(), thabo.employeeCode().toLowerCase(), " " + thabo.phone().substring(0, 3) + " " + thabo.phone().substring(3) + " ")) {
            String before = device(thabo);
            activate(codeFor(thabo), who);
            assertNotEquals(before, device(thabo));
            assertEquals("REPLACED", jdbc.queryForObject("SELECT status FROM security_devices WHERE device_hardware_id = ?", String.class, before));
            assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM security_devices WHERE device_hardware_id = ? AND guard_id = ?", String.class, device(thabo), thabo.id()));
        }
        assertEquals(3, told("GUARD_DEVICE_REPLACED"));
    }

    @Test @DisplayName("Another guard with the right code, a wrong code, an unknown guard, a used, expired or replaced code: one and the same answer, and nothing changes")
    void refusedAlike() {
        String code = codeFor(thabo), before = device(thabo), first = refusal(code, lerato.phone());
        assertEquals(first, refusal(other(code), thabo.phone()));
        assertEquals(first, refusal(code, "0000000000"));
        assertEquals(first, refusal(code, "NOBODY"));
        assertEquals(before, device(thabo));
        activate(code, thabo.phone());
        assertEquals(first, refusal(code, thabo.phone()));
        String replaced = codeFor(thabo), newest = codeFor(thabo);
        if (!replaced.equals(newest)) assertEquals(first, refusal(replaced, thabo.phone()));
        jdbc.update("UPDATE guard_device_activation_codes SET expires_at = now() - interval '1 minute' WHERE guard_id = ?", thabo.id());
        assertEquals(first, refusal(newest, thabo.phone()));
    }

    @Test @DisplayName("Five wrong tries and the code is dead, also for the right guard; the supervisor hears it once; a new code works")
    void lock() {
        String code = codeFor(thabo), first = refusal(other(code), thabo.phone());
        for (int i = 2; i <= 5; i++) { assertEquals(i - 1, failures(thabo)); refusal(other(code), i % 2 == 0 ? thabo.employeeCode() : thabo.phone()); }
        assertEquals(5, failures(thabo));
        assertEquals(first, refusal(code, thabo.phone()), "locked says the same as wrong");
        assertEquals(1, told("GUARD_ACTIVATION_LOCKED"));
        assertEquals(5, failures(thabo));
        activate(codeFor(thabo), thabo.phone());
    }

    @Test @DisplayName("Tries with somebody else's name do not lock the guard who has the code")
    void otherGuardIsNotLocked() {
        String code = codeFor(thabo);
        for (int i = 0; i < 8; i++) refusal(code, lerato.phone());
        assertEquals(0, failures(thabo));
        activate(code, thabo.phone());
    }

    @Test @DisplayName("Twenty tries at the same moment count as twenty: not more than five are looked at, and the right one of two equal requests gives one phone")
    void atTheSameMoment() throws Exception {
        String code = codeFor(thabo);
        assertEquals(20, run(20, () -> activate(other(code), thabo.phone())));
        assertEquals(5, failures(thabo));
        assertEquals(1, told("GUARD_ACTIVATION_LOCKED"));
        for (int i = 0; i < 10; i++) { String next = codeFor(lerato); assertEquals(1, run(2, () -> activate(next, lerato.phone()))); }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM security_devices WHERE guard_id = ? AND status = 'ACTIVE'", Integer.class, lerato.id()));
    }

    /** How many were refused. */
    private int run(int times, Runnable what) throws Exception {
        var gate = new CyclicBarrier(times);
        var pool = Executors.newFixedThreadPool(times);
        List<Future<Boolean>> all = new ArrayList<>();
        for (int i = 0; i < times; i++) all.add(pool.submit(() -> { gate.await(); try { what.run(); return false; } catch (HandyFlowException e) { return true; } }));
        pool.shutdown();
        int refused = 0;
        for (var f : all) if (f.get()) refused++;
        return refused;
    }

    @Test @DisplayName("One person, one phone number, two companies: the code of each company replaces the phone there only")
    void twoCompanies() {
        UUID second = company();
        Person there = guard(second, "Thabo", thabo.phone());
        String before = device(thabo);
        activate(codeFor(second, there), thabo.phone());
        assertEquals(before, device(thabo));
        assertTrue(device(there).startsWith("new-"));
    }

    @Test @DisplayName("A phone that belongs to somebody else is refused, and the code can still be used on another phone")
    void phoneOfSomebodyElse() {
        String code = codeFor(thabo);
        assertEquals("DEVICE_IN_USE", assertThrows(HandyFlowException.class, () -> auth.activateDeviceReplacement(code, thabo.phone(), device(lerato), null)).getErrorCode());
        activate(code, thabo.phone());
    }

    @Test @DisplayName("Without the guard's phone or employee code: refused, and the code still works")
    void codeAlone() {
        String code = codeFor(thabo);
        for (String nothing : new String[]{null, "", " "})
            assertEquals("MISSING_IDENTIFIER", assertThrows(HandyFlowException.class, () -> activate(code, nothing)).getErrorCode());
        activate(code, thabo.phone());
    }
}
