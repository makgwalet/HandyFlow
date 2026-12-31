package za.co.handyflow.platform.ap.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.ap.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** The setting "whoever confirms a batch as paid is somebody else than who released it" (handyflow.ap.confirmer-differs-from=RELEASER), and two people at the same moment. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class BatchConfirmerIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("handyflow.ap.confirmer-differs-from", () -> "RELEASER");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    static final String EVERYTHING = "AP_READ,AP_MANAGE,AP_APPROVE,AP_PAY,AP_SUPPLIER_BANKING";

    @Autowired JdbcTemplate jdbc;
    @Autowired ApController api;
    @Autowired AccountingFacade accounting;

    final UUID t = UUID.randomUUID();
    final LocalDate today = LocalDate.now();
    UUID ann, ben, bank;

    @BeforeEach void aCompany() {
        company(t);
        ann = person(t, "Ann", EVERYTHING);
        accounting.getAccounts(TenantId.of(t));   // the standard chart
        bank = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_bank_accounts (id, tenant_id, bank_name, account_name, account_number, account_type, account_id, active) SELECT ?, ?, 'FNB', 'Main', '1', 'CURRENT', id, TRUE FROM acc_accounts WHERE tenant_id = ? AND account_code = '1010'", bank, t, t);
        as(ann);
    }

    @AfterEach void signOut() { SecurityContextHolder.clearContext(); TenantContext.clear(); }

    private void company(UUID id) { jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Zeta', ?, ?, 'ACTIVE')", id, id, "z" + id, id + "@example.com"); }

    private UUID person(UUID company, String name, String permissions) {
        UUID u = UUID.randomUUID(), role = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, status) VALUES (?, ?, ?, '!', ?, 'X', 'ACTIVE')", u, company, name + u + "@example.com", name);
        jdbc.update("INSERT INTO roles (id, tenant_id, name) VALUES (?, ?, ?)", role, company, "R" + role);
        jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE name = ANY (string_to_array(?, ','))", role, permissions);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", u, role);
        return u;
    }

    private void as(UUID person) {
        List<String> rights = jdbc.queryForList("SELECT p.name FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = ?", String.class, person);
        TenantContext.setTenantId(jdbc.queryForObject("SELECT tenant_id::text FROM users WHERE id = ?", String.class, person));
        TenantContext.setUserId(person.toString());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("x", null, rights.stream().map(SimpleGrantedAuthority::new).toList()));
    }

    private void withBen() { ben = person(t, "Ben", EVERYTHING); }

    /** Switched on by the person who is signed in. */
    private void strict() { assertTrue(api.switchPaymentChecksOn().getBody().getData().on()); }

    private UUID bill(String number) { return bill(number, "100"); }
    private UUID bill(String number, String amount) { return api.createBill(new CreateBillRequest(null, "Alpha", number, today, today.plusDays(30), "OTHER", "Stock", new BigDecimal(amount), BigDecimal.ZERO, null, null, null, null, null)).getBody().getData().id(); }
    private String approve(UUID bill) { return api.approveBill(bill).getBody().getData().status(); }
    private UUID batch(UUID... bills) { return api.createBatch(new CreateBatchRequest(bank, "Run", today, List.of(bills))).getBody().getData().id(); }
    private String release(UUID batch) { return api.submitBatch(batch).getBody().getData().status(); }
    private String confirm(UUID batch) { return api.confirmBatchPaid(batch, new ConfirmBatchPaidRequest("EFT 1")).getBody().getData().status(); }
    private UUID banking(String supplier) { return api.createSupplierBanking(new SupplierBankingRequest(supplier, "FNB", supplier, "6200123", "250655", null, null, null)).getBody().getData().id(); }
    private void bankingBy(UUID enters, UUID checks) { as(enters); UUID id = banking("Alpha"); as(checks); api.verifySupplierBanking(id, null); }
    private int exceptions() { return jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE tenant_id = ? AND action = 'SOLE_APPROVER_SELF_APPROVAL'", Integer.class, t); }
    private static void refused(String code, Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    private UUID released() {
        UUID id = bill("1");
        as(ben == null ? ann : ben); approve(id);
        bankingBy(ann, ben == null ? ann : ben);
        as(ann); UUID run = batch(id);
        as(ben == null ? ann : ben); release(run);
        return run;
    }

    @Test @DisplayName("Two people: who released it does not confirm it, who made it may")
    void twoPeople() {
        withBen();
        strict();
        UUID run = released();
        refused("SAME_PERSON", () -> confirm(run));
        assertEquals(List.of("Ann X"), api.nextForBatch(run).getBody().getData().people());
        as(ann);
        assertEquals("PAID", confirm(run));
        assertEquals(0, exceptions());
    }

    @Test @DisplayName("One person still confirms, on record")
    void onePerson() {
        strict();
        UUID run = released();
        int before = exceptions();
        assertEquals("PAID", confirm(run));
        assertEquals(before + 1, exceptions());
    }

    @Test @DisplayName("Not switched on: the setting does nothing")
    void switchedOff() {
        withBen();
        assertEquals("PAID", confirm(released()));
    }

    @Test @DisplayName("Two people confirm at the same moment, twenty times: every bill is paid once")
    void atTheSameMoment() throws Exception {
        withBen();
        for (int i = 0; i < 20; i++) {
            as(ann); UUID id = bill("S" + i); as(ben); approve(id);
            UUID run = batch(id);
            as(ann); release(run);
            var gate = new CyclicBarrier(2);
            var pool = Executors.newFixedThreadPool(2);
            List<Future<String>> both = new ArrayList<>();
            for (UUID person : List.of(ann, ben)) both.add(pool.submit(() -> { as(person); gate.await(); try { return confirm(run); } catch (RuntimeException e) { return "refused"; } finally { signOut(); } }));
            pool.shutdown();
            assertEquals(List.of("PAID", "refused"), Stream.of(both.get(0).get(), both.get(1).get()).sorted().toList());
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ap_bill_payments WHERE bill_id = ?", Integer.class, id));
        }
    }
}
