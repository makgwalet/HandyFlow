package za.co.handyflow.platform.ap.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.ap.application.internal.ApService;
import za.co.handyflow.platform.ap.dto.*;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Who may do what with a supplier bill and a payment batch, through the controller, as one person after another. First the companies that have no second person: they must still be able
 * to pay. Then one person in a bigger company, who must be refused at every step. Needs Docker; skipped, not failed, without it.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class PayAloneIntegrationTest {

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

    static final String EVERYTHING = "AP_READ,AP_MANAGE,AP_APPROVE,AP_PAY,AP_SUPPLIER_BANKING";

    @Autowired JdbcTemplate jdbc;
    @Autowired ApController api;
    @Autowired ApService ap;
    @Autowired ApprovalFacade approvals;
    @Autowired AccountingFacade accounting;

    final UUID t = UUID.randomUUID();
    final LocalDate today = LocalDate.now();
    UUID ann, ben, cas, bank;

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
    private void withCas() { cas = person(t, "Cas", EVERYTHING); }

    /** Switched on by the person who is signed in. */
    private void strict() { assertTrue(api.switchPaymentChecksOn().getBody().getData().on()); }

    private UUID bill(String number) { return bill(number, "100"); }
    private UUID bill(String number, String amount) { return api.createBill(new CreateBillRequest(null, "Alpha", number, today, today.plusDays(30), "OTHER", "Stock", new BigDecimal(amount), BigDecimal.ZERO, null, null, null, null, null)).getBody().getData().id(); }
    private String approve(UUID bill) { return api.approveBill(bill).getBody().getData().status(); }
    private String pay(UUID bill) { return api.payBill(bill, new PayBillRequest("x", bank)).getBody().getData().status(); }
    private UUID batch(UUID... bills) { return api.createBatch(new CreateBatchRequest(bank, "Run", today, List.of(bills))).getBody().getData().id(); }
    private String release(UUID batch) { return api.submitBatch(batch).getBody().getData().status(); }
    private String confirm(UUID batch) { return api.confirmBatchPaid(batch, new ConfirmBatchPaidRequest("EFT 1")).getBody().getData().status(); }
    private String export(UUID batch) { return new String(api.exportBatch(batch).getBody(), StandardCharsets.UTF_8); }
    private void change(UUID bill, String amount) { api.updateBill(bill, new UpdateBillRequest(null, null, null, null, null, null, new BigDecimal(amount), null, null)); }
    private UUID banking(String supplier) { return api.createSupplierBanking(new SupplierBankingRequest(supplier, "FNB", supplier, "6200123", "250655", null, null, null)).getBody().getData().id(); }
    private void bankingBy(UUID enters, UUID checks) { as(enters); UUID id = banking("Alpha"); as(checks); api.verifySupplierBanking(id, null); }
    private String status(UUID bill) { return jdbc.queryForObject("SELECT status FROM ap_bills WHERE id = ?", String.class, bill); }
    private int exceptions() { return jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE tenant_id = ? AND action = 'SOLE_APPROVER_SELF_APPROVAL'", Integer.class, t); }
    private static void refused(String code, Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    // ── Companies without a second person ────────────────────────────────────

    @Test @DisplayName("One person: captures, approves (also above R10 000, which takes two approvals), checks the bank details, releases, exports and confirms; each exception is recorded")
    void onePersonCanStillPay() {
        strict();
        UUID small = bill("1"), big = bill("2", "20000");
        assertEquals("APPROVED", approve(small));
        assertEquals("SECOND_APPROVAL", approve(big));
        assertEquals("APPROVED", approve(big));
        assertEquals(3, exceptions());
        bankingBy(ann, ann);
        UUID run = batch(small, big);
        assertEquals("SUBMITTED", release(run));
        assertTrue(export(run).contains("Alpha,6200123,250655,20000.00,EFT-0001-2"));
        assertEquals("PAID", confirm(run));
        assertEquals(5, exceptions());
        UUID single = bill("3");
        approve(single);
        assertEquals("PAID", pay(single));
        assertEquals(7, exceptions());
    }

    @Test @DisplayName("Others work in the company, but nobody else has the right: the same")
    void aloneWithTheRight() {
        person(t, "Clerk", "AP_READ,AP_MANAGE");
        strict();
        UUID id = bill("1");
        assertTrue(api.nextForBill(id).getBody().getData().exception());
        assertEquals("APPROVED", approve(id));
        assertEquals(1, exceptions());
    }

    @Test @DisplayName("Two people: a bill above R10 000 gets its two approvals from both, and payment needs both")
    void twoPeople() {
        withBen();
        strict();
        UUID big = bill("1", "20000");
        refused("SAME_PERSON", () -> approve(big));
        as(ben);
        assertEquals("SECOND_APPROVAL", approve(big));
        refused("SAME_PERSON", () -> approve(big));
        as(ann);
        assertEquals("APPROVED", approve(big));
        assertEquals(1, exceptions());
        bankingBy(ann, ben);
        as(ann);
        UUID run = batch(big);
        refused("SAME_PERSON", () -> release(run));
        as(ben);
        release(run);
        export(run);
        assertEquals("PAID", confirm(run));
    }

    @Test @DisplayName("Two people, and the second corrects the amount: the first approves what the second made of it, not the other way round")
    void twoPeopleAndACorrection() {
        withBen();
        strict();
        UUID id = bill("1");
        as(ben);
        change(id, "120");
        refused("SAME_PERSON", () -> approve(id));
        assertEquals(List.of("Ann X"), api.nextForBill(id).getBody().getData().people());
        as(ann);
        assertEquals("APPROVED", approve(id));
    }

    @Test @DisplayName("Three people: two approvals from two people who had no hand in the bill")
    void threePeople() {
        withBen(); withCas();
        strict();
        UUID big = bill("1", "20000");
        as(ben); approve(big);
        as(ann); refused("SAME_PERSON", () -> approve(big));
        as(cas); assertEquals("APPROVED", approve(big));
        assertEquals(0, exceptions());
    }

    // ── One person who tries to pay alone ─────────────────────────────────────

    @Test @DisplayName("Alone in a company with others: refused at every step")
    void payAlone() {
        withBen();
        strict();
        UUID id = bill("1");
        refused("SAME_PERSON", () -> approve(id));
        refused("SAME_PERSON", () -> pay(id));
        refused("BILL_NOT_APPROVED", () -> batch(id));
        refused("SAME_PERSON", () -> { change(id, "99"); approve(id); });
        as(ben); approve(id); as(ann);                                  // somebody approves it
        refused("SAME_PERSON", () -> pay(id));
        UUID details = banking("Alpha");
        refused("SAME_PERSON", () -> api.verifySupplierBanking(details, null));
        UUID run = batch(id);
        refused("BATCH_NOT_RELEASED", () -> export(run));
        refused("BATCH_NOT_RELEASED", () -> confirm(run));
        refused("SAME_PERSON", () -> release(run));
        as(ben);
        refused("BANKING_NOT_CHECKED", () -> release(run));
        assertEquals("APPROVED", status(id));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ap_bill_payments WHERE tenant_id = ?", Integer.class, t));
    }

    @Test @DisplayName("A recurring bill does not go around it: its template's maker, or who changed the amount, captured it")
    void recurring() {
        withBen();
        strict();
        UUID template = api.createRecurringTemplate(new CreateRecurringBillTemplateRequest(null, "Alpha", "RENT", "Rent", new BigDecimal("100"), null, 1, 7, null)).getBody().getData().id();
        UUID first = api.generateRecurringBillNow(template).getBody().getData().id();
        refused("SAME_PERSON", () -> approve(first));
        as(ben);
        api.updateRecurringTemplate(template, new UpdateRecurringBillTemplateRequest("Rent", new BigDecimal("900"), null, 1, 7, null));
        UUID second = api.generateRecurringBillNow(template).getBody().getData().id();
        refused("SAME_PERSON", () -> approve(second));
        as(ann);
        assertEquals("APPROVED", approve(second));
    }

    @Test @DisplayName("The rights themselves: each step asks for its own, and a clerk who only captures does none of the others")
    void rights() {
        withBen();
        strict();
        UUID id = bill("1"), clerk = person(t, "Clerk", "AP_READ,AP_MANAGE");
        as(ben); approve(id); as(ann);
        UUID run = batch(id), waiting = bill("2");
        as(clerk);
        for (Executable step : List.<Executable>of(() -> approve(waiting), () -> api.rejectBill(waiting, new RejectBillRequest("Wrong price")), () -> pay(id), () -> release(run), () -> confirm(run),
                () -> api.switchPaymentChecksOn(), () -> banking("Alpha")))
            assertThrows(AccessDeniedException.class, step);
        assertFalse(api.nextForBill(waiting).getBody().getData().you());
        assertEquals(List.of("Ben X"), api.nextForBill(waiting).getBody().getData().people());
    }

    @Test @DisplayName("The Billing rights open nothing here")
    void billingRights() {
        UUID id = bill("1"), owner = person(t, "Bea", "BILLING_READ,BILLING_MANAGE");
        as(owner);
        for (Executable step : List.<Executable>of(() -> api.getBill(id), () -> api.getSummary(), () -> api.getSupplierBanking(), () -> change(id, "5"), () -> bill("2"), () -> api.cancelBill(id, new CancelBillRequest("Captured twice"))))
            assertThrows(AccessDeniedException.class, step);
    }

    // ── The one check ─────────────────────────────────────────────────────────

    @Test @DisplayName("No bank details, unchecked bank details, and a hold at Supply Chain stop a batch and a single payment alike")
    void theOneCheck() {
        withBen();
        strict();
        UUID a = bill("1"), b = bill("2");
        as(ben); approve(a); approve(b); as(ann);
        UUID run = batch(a);
        as(ben);
        refused("BANKING_MISSING", () -> release(run));
        refused("BANKING_MISSING", () -> pay(b));
        assertTrue(api.nextForBatch(run).getBody().getData().problem().contains("Alpha"));
        as(ann); UUID details = banking("ALPHA"); as(ben);
        refused("BANKING_NOT_CHECKED", () -> release(run));
        refused("BANKING_NOT_CHECKED", () -> pay(b));
        api.verifySupplierBanking(details, null);
        jdbc.update("INSERT INTO sc_suppliers (id, tenant_id, name, bank_account) VALUES (?, ?, 'Alpha', '999')", UUID.randomUUID(), t);
        refused("PAYMENT_HELD", () -> release(run));
        refused("PAYMENT_HELD", () -> pay(b));
        jdbc.update("UPDATE sc_suppliers SET bank_account = '620 0123' WHERE tenant_id = ?", t);
        assertNull(api.nextForBatch(run).getBody().getData().problem());
        release(run);
        assertEquals("PAID", pay(b));
        // changed again after the release: neither the file nor the confirmation
        api.updateSupplierBanking(details, new SupplierBankingRequest("ALPHA", "FNB", "ALPHA", "777", "250655", null, null, null));
        refused("BANKING_NOT_CHECKED", () -> export(run));
        refused("BANKING_NOT_CHECKED", () -> confirm(run));
    }

    @Test @DisplayName("A bill in a live batch is not cancelled; one that is cancelled or paid behind the batch's back stops it")
    void cancelledBillAndBatch() {
        withBen();
        strict();
        bankingBy(ann, ben);
        as(ann); UUID id = bill("1"); as(ben); approve(id); as(ann);
        UUID run = batch(id);
        refused("BILL_IN_BATCH", () -> api.cancelBill(id, new CancelBillRequest("Captured twice")));
        as(ben); release(run);
        refused("BILL_IN_BATCH", () -> api.cancelBill(id, new CancelBillRequest("Captured twice")));
        jdbc.update("UPDATE ap_bills SET status = 'CANCELLED' WHERE id = ?", id);      // as bills cancelled before V1548 can be
        refused("BILL_NOT_APPROVED", () -> export(run));
        refused("BILL_NOT_APPROVED", () -> confirm(run));
        jdbc.update("UPDATE ap_bills SET status = 'PARTIALLY_PAID', paid_amount = 40 WHERE id = ?", id);
        refused("BATCH_AMOUNTS_CHANGED", () -> export(run));
        refused("BATCH_AMOUNTS_CHANGED", () -> confirm(run));
    }

    @Test @DisplayName("The bank file: after the release, with AP_PAY, and who took it with the hash of exactly that file")
    void bankFile() throws Exception {
        withBen();
        UUID reader = person(t, "Reader", "AP_READ");
        strict();
        bankingBy(ann, ben);
        as(ann); UUID id = bill("1"); as(ben); approve(id); as(ann);
        UUID run = batch(id);
        refused("BATCH_NOT_RELEASED", () -> export(run));
        as(ben); release(run);
        as(reader); refused("NOT_AUTHORIZED", () -> export(run));
        as(ann);
        String file = export(run);
        BatchResponse b = api.getBatch(run).getBody().getData();
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBytes(StandardCharsets.UTF_8))), b.exportSha256());
        assertEquals("Ann X", b.exportedByName());
        assertEquals("Ben X", b.releasedByName());
        as(ben); export(run);
        assertEquals(2, api.getBatch(run).getBody().getData().exportCount());
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE tenant_id = ? AND action = 'AP_BATCH_EXPORTED' AND after_json->>'sha256' = ?", Integer.class, t, b.exportSha256()));
        confirm(run);
        refused("BATCH_CLOSED", () -> export(run));
        refused("BATCH_PAID", () -> confirm(run));
        refused("BATCH_NOT_DRAFT", () -> release(run));
    }

    // ── Changing and approving ────────────────────────────────────────────────

    @Test @DisplayName("Every change is kept with old and new values, and whoever changed the amount, supplier or dates does not approve; a new description does not count")
    void changes() {
        withBen(); withCas();
        strict();
        UUID id = bill("1");
        as(cas);
        api.updateBill(id, new UpdateBillRequest(null, null, null, null, null, "Steel", null, null, null));
        change(id, "100.00");                                            // the same amount: no change
        as(ben);
        api.updateBill(id, new UpdateBillRequest("Beta", null, null, today.plusDays(5), null, null, new BigDecimal("900"), null, null));
        change(id, "100"); // and back again
        refused("SAME_PERSON", () -> approve(id));
        List<BillEventResponse> history = api.getBillHistory(id).getBody().getData();
        assertEquals(3, history.size());
        assertEquals(List.of("100.00", "900"), history.get(1).changes().get("amount"));
        assertEquals(List.of("Alpha", "Beta"), history.get(1).changes().get("supplierName"));
        assertEquals("Ben X", history.get(1).actorName());
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE ap_bill_events SET actor_id = NULL WHERE bill_id = ?", id));
        assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM ap_bill_events WHERE bill_id = ?", id));
        assertEquals(List.of("Cas X"), api.nextForBill(id).getBody().getData().people());
        as(cas);
        assertEquals("APPROVED", approve(id));
        refused("BILL_NOT_EDITABLE", () -> change(id, "5"));
    }

    @Test @DisplayName("The Approvals inbox asks the same, and a bill with one approval there cannot be changed any more")
    void inbox() {
        withBen(); withCas();
        strict();
        UUID id = bill("1", "20000");
        as(ben); change(id, "30000"); as(cas);
        approve(id);
        TenantId tenant = TenantId.of(t);
        UUID second = approvals.getLatestRequestForEntity(tenant, "ap", "BILL", id).orElseThrow().steps().stream().filter(s -> "PENDING".equals(s.status())).findFirst().orElseThrow().id();
        List<String> rights = List.of("AP_APPROVE");
        refused("SAME_PERSON", () -> approvals.actOnStep(tenant, second, cas, rights, "APPROVE", null, null));
        refused("SAME_PERSON", () -> approvals.actOnStep(tenant, second, ben, rights, "APPROVE", null, null));
        jdbc.update("UPDATE ap_bills SET status = 'DRAFT' WHERE id = ?", id);           // what a first approval in the inbox leaves
        refused("APPROVAL_STARTED", () -> change(id, "5"));
    }

    // ── Rejecting ─────────────────────────────────────────────────────────────

    @Test @DisplayName("Reject with a reason, small or large, before or after the first approval; correct it, and it can be approved")
    void reject() {
        withBen(); withCas();
        strict();
        TenantId tenant = TenantId.of(t);
        for (String amount : List.of("100", "20000")) {
            as(ann);
            UUID id = bill("R" + amount, amount);
            as(ben);
            refused("REJECT_REASON_REQUIRED", () -> api.rejectBill(id, new RejectBillRequest(" no ")));
            refused("REJECT_REASON_REQUIRED", () -> api.rejectBill(id, null));
            if (amount.equals("20000")) { approve(id); as(cas); }
            BillResponse rejected = api.rejectBill(id, new RejectBillRequest("Wrong price")).getBody().getData();
            assertEquals("REJECTED", rejected.status());
            assertEquals("Wrong price", rejected.rejectionReason());
            var request = approvals.getLatestRequestForEntity(tenant, "ap", "BILL", id).orElseThrow();
            assertEquals("REJECTED", request.status());
            assertTrue(request.steps().stream().anyMatch(s -> "REJECTED".equals(s.status()) && "Wrong price".equals(s.comment())));
            refused("BILL_REJECTED", () -> api.rejectBill(id, new RejectBillRequest("Wrong price")));
            as(ann);
            assertEquals("CORRECT", api.nextForBill(id).getBody().getData().action());
            change(id, amount.equals("100") ? "90" : "19000");
            as(ben); approve(id);
            if (amount.equals("20000")) { as(cas); approve(id); }
            assertEquals("APPROVED", status(id));
            // the message about the old rejection comes late
            ap.rejectBillFromEngine(tenant, id);
            assertEquals("APPROVED", status(id));
            refused("BILL_ALREADY_APPROVED", () -> api.rejectBill(id, new RejectBillRequest("Wrong price")));
            refused("BILL_ALREADY_APPROVED", () -> approve(id));
        }
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM acc_journal_entries WHERE tenant_id = ? AND status = 'POSTED'", Integer.class, t));
    }

    // ── The switch, and other companies ───────────────────────────────────────

    @Test @DisplayName("Not switched on: as before, but cancelled bills never go into the file and everything is recorded")
    void switchedOff() {
        withBen();
        PaymentChecksResponse checks = api.getPaymentChecks().getBody().getData();
        assertFalse(checks.on());
        UUID id = bill("1");
        as(ben); change(id, "120");
        assertEquals("APPROVED", approve(id));
        as(ann);
        assertEquals(List.of("Alpha"), api.getPaymentChecks().getBody().getData().suppliersWithoutDetails());
        UUID run = batch(id);
        assertTrue(export(run).startsWith("Supplier Name"));
        assertEquals("PAID", confirm(run));
        assertEquals("Ann X", api.getBatch(run).getBody().getData().exportedByName());
        strict(); strict();
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ap_payment_check_changes WHERE tenant_id = ?", Integer.class, t));
    }

    @Test @DisplayName("Another company's bill and batch are not found, whatever is asked")
    void otherCompany() {
        withBen();
        UUID id = bill("1");
        as(ben); approve(id);
        UUID run = batch(id), other = UUID.randomUUID();
        company(other);
        as(person(other, "Eve", EVERYTHING));
        for (Executable ask : List.<Executable>of(() -> api.rejectBill(id, new RejectBillRequest("Wrong price")), () -> api.nextForBill(id), () -> api.getBillHistory(id), () -> api.nextForBatch(run),
                () -> approve(id), () -> pay(id), () -> change(id, "5"), () -> release(run), () -> export(run), () -> confirm(run), () -> api.cancelBatch(run)))
            assertThrows(ResourceNotFoundException.class, ask);
        assertTrue(api.getPaymentChecks().getBody().getData().suppliersWithoutDetails().isEmpty());
        assertEquals("APPROVED", status(id));
    }
}
