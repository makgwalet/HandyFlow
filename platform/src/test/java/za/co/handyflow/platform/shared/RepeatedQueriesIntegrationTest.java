package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.fleet.application.internal.FleetService;
import za.co.handyflow.platform.hr.application.internal.EmployeeViewService;
import za.co.handyflow.platform.hr.application.internal.HrManagerAccess;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.application.internal.UserManagementService;
import za.co.handyflow.platform.invoicing.application.internal.CreditNoteService;
import za.co.handyflow.platform.invoicing.application.internal.ReceiptService;
import za.co.handyflow.platform.invoicing.application.internal.StatementOfAccountService;
import za.co.handyflow.platform.invoicing.application.internal.WriteOffService;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ten repeated queries of audit tab 8. Each list is read with 2 rows and again with 12: it must send as many statements the second time.
 * Needs Docker; skipped, not failed, without it.
 */
@SpringBootTest
@Import(QueryCounter.class)
@Testcontainers(disabledWithoutDocker = true)
class RepeatedQueriesIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    private static final PageRequest PAGE = PageRequest.of(0, 50);

    @Autowired JdbcTemplate jdbc;
    @Autowired UserManagementService users;
    @Autowired FleetService fleet;
    @Autowired CreditNoteService creditNotes;
    @Autowired StatementOfAccountService statements;
    @Autowired WriteOffService writeOffs;
    @Autowired ReceiptService receipts;
    @Autowired HrManagerAccess managers;
    @Autowired EmployeeViewService employees;
    @Autowired EntitlementSource entitlements;

    private TenantId t;
    private UUID id;
    private int n;

    @BeforeEach void aCompany() {
        id = UUID.randomUUID();
        t = TenantId.of(id);
        n = 0;
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Counted', ?, ?, 'ACTIVE')", id, id, "c-" + id, id + "@example.com");
        TenantContext.setTenantId(id.toString());
    }

    @AfterEach void leave() { TenantContext.clear(); }

    @Test @DisplayName("1. UserManagementService.getUsers") void users() {
        sameStatements(() -> { UUID role = role(); link(role, person(), person()); }, () -> assertTrue(users.getUsers(t).size() >= 2));
    }

    @Test @DisplayName("2. UserManagementService.getRoles") void roles() {
        sameStatements(() -> link(role(), person()), () -> assertTrue(users.getRoles(t).stream().allMatch(r -> r.userCount() == 1)));
    }

    @Test @DisplayName("3. FleetService.getAllTrips") void trips() {
        sameStatements(() -> {
            UUID v = UUID.randomUUID();
            jdbc.update("INSERT INTO fleet_vehicles (id, tenant_id, registration, make, model, vehicle_type) VALUES (?, ?, ?, 'Toyota', 'Hilux', 'BAKKIE')", v, id, "REG" + n);
            jdbc.update("INSERT INTO fleet_trips (id, tenant_id, vehicle_id, start_odometer, start_at) VALUES (gen_random_uuid(), ?, ?, 1, now())", id, v);
        }, () -> assertTrue(fleet.getAllTrips(t, null, PAGE).stream().allMatch(x -> x.registration().startsWith("REG"))));
    }

    @Test @DisplayName("4. CreditNoteService.getCreditNotes") void creditNotes() {
        UUID customer = customer();
        sameStatements(() -> creditNote(invoice(customer)), () -> assertTrue(creditNotes.getCreditNotes(t, PAGE).stream().allMatch(c -> c.invoiceNumber().startsWith("INV"))));
    }

    @Test @DisplayName("5. StatementOfAccountService.ledgerTxns") void statement() {
        UUID customer = customer();
        sameStatements(() -> { UUID i = invoice(customer); creditNote(i); writeOff(i); }, () -> assertEquals(n, statements.buildStatement(t, customer, null, null).lines().size()));
    }

    @Test @DisplayName("6. WriteOffService.list") void writeOffs() {
        UUID customer = customer();
        sameStatements(() -> writeOff(invoice(customer)), () -> assertTrue(writeOffs.list(t, null).stream().allMatch(w -> w.invoiceNumber().startsWith("INV"))));
    }

    @Test @DisplayName("7. ReceiptService.forCustomer") void receipts() {
        UUID customer = customer();
        sameStatements(() -> {
            UUID r = UUID.randomUUID(), i = invoice(customer);
            jdbc.update("INSERT INTO customer_receipts (id, tenant_id, customer_id, receipt_number, kind, amount, allocated, received_on) VALUES (?, ?, ?, ?, 'PAYMENT', 100, 40, current_date)", r, id, customer, "RC" + n);
            jdbc.update("INSERT INTO receipt_allocations (id, tenant_id, receipt_id, invoice_id, amount) VALUES (gen_random_uuid(), ?, ?, ?, 40)", id, r, i);
        }, () -> assertTrue(receipts.forCustomer(t, customer).stream().allMatch(r -> r.allocations().size() == 1)));
    }

    @Test @DisplayName("8. HrManagerAccess.isManager") void isManager() {
        UUID boss = UUID.randomUUID();
        UUID bossId = employee(null, boss);
        var signedIn = new UsernamePasswordAuthenticationToken(boss.toString(), null, List.of());
        List<String> sent = sameStatements(() -> employee(bossId, null), () -> assertTrue(managers.isManager(signedIn)));
        assertEquals(1, sent.size());
    }

    @Test @DisplayName("9. EmployeeViewService.names and teamOf") void employees() {
        UUID boss = UUID.randomUUID();
        UUID bossId = employee(null, boss);
        sameStatements(() -> employee(bossId, null), () -> {
            assertTrue(employees.list(t, null, null, PAGE, Set.of("HR_READ"), UUID.randomUUID()).stream().filter(e -> !e.id().equals(bossId)).allMatch(e -> "First Last".equals(e.managerName())));
            assertEquals(n + 1, employees.teamOf(t, boss).size());
        });
    }

    @Test @DisplayName("10. EntitlementService") void entitlement() {
        entitlements.of(t);
        assertEquals(List.of(), QueryCounter.of(() -> { entitlements.of(t); entitlements.of(t); entitlements.of(t); }), "one snapshot is kept for 60 seconds");
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private List<String> sameStatements(Runnable oneMore, Runnable read) {
        for (int i = 0; i < 2; i++) { n++; oneMore.run(); }
        read.run();                                     // whatever is only read the first time
        List<String> few = QueryCounter.of(read);
        for (int i = 0; i < 10; i++) { n++; oneMore.run(); }
        List<String> many = QueryCounter.of(read);
        assertTrue(!few.isEmpty(), "the counter should see the statements");
        assertEquals(few.size(), many.size(), () -> "2 rows took " + few.size() + " statements and 12 rows " + many.size() + ":\n" + String.join("\n", many));
        return many;
    }

    private UUID role() {
        UUID r = UUID.randomUUID();
        jdbc.update("INSERT INTO roles (id, tenant_id, name) VALUES (?, ?, ?)", r, id, "ROLE" + n);
        jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions ORDER BY name LIMIT 3", r);
        return r;
    }

    private UUID person() {
        UUID u = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name) VALUES (?, ?, ?, 'x', 'First', 'Last')", u, id, u + "@example.com");
        return u;
    }

    private void link(UUID role, UUID... people) {
        for (UUID p : people) jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", p, role);
    }

    private UUID customer() {
        UUID c = UUID.randomUUID();
        jdbc.update("INSERT INTO customers (id, tenant_id, name) VALUES (?, ?, 'Customer')", c, id);
        return c;
    }

    private UUID invoice(UUID customer) {
        UUID i = UUID.randomUUID();
        jdbc.update("INSERT INTO invoices (id, tenant_id, customer_id, invoice_number, status, total, issued_at, due_date) VALUES (?, ?, ?, ?, 'ISSUED', 100, now(), current_date)", i, id, customer, "INV" + n);
        return i;
    }

    private void creditNote(UUID invoice) {
        jdbc.update("INSERT INTO credit_notes (id, tenant_id, invoice_id, credit_note_number, subtotal, vat_total, total, status, issued_at) VALUES (gen_random_uuid(), ?, ?, ?, 10, 0, 10, 'ISSUED', now())", id, invoice, "CN" + n);
    }

    private void writeOff(UUID invoice) {
        jdbc.update("INSERT INTO invoice_write_offs (id, tenant_id, invoice_id, seq, amount, reason, status, written_off_on) VALUES (gen_random_uuid(), ?, ?, 1, 5, 'x', 'APPROVED', current_date)", id, invoice);
    }

    private UUID employee(UUID manager, UUID signIn) {
        UUID e = UUID.randomUUID();
        jdbc.update("INSERT INTO hr_employees (id, tenant_id, employee_number, first_name, last_name, start_date, gross_salary, manager_id, user_id) VALUES (?, ?, ?, 'First', 'Last', '2024-01-01', 1, ?, ?)",
                e, id, "E" + e.toString().substring(0, 8), manager, signIn);
        return e;
    }
}
