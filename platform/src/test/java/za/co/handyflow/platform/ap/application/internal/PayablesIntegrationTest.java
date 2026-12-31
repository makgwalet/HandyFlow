package za.co.handyflow.platform.ap.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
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
import za.co.handyflow.platform.ap.application.ApFacade;
import za.co.handyflow.platform.ap.dto.BillResponse;
import za.co.handyflow.platform.ap.dto.CancelledBillWithJournal;
import za.co.handyflow.platform.ap.dto.ConfirmBatchPaidRequest;
import za.co.handyflow.platform.ap.dto.CreateApCreditNoteRequest;
import za.co.handyflow.platform.ap.dto.CreateBatchRequest;
import za.co.handyflow.platform.ap.dto.CreateBillRequest;
import za.co.handyflow.platform.ap.dto.PayBillRequest;
import za.co.handyflow.platform.ap.dto.UpdateBillRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Supplier bills against a real database: the hand-off from other modules, cancelling, batches and bill numbers. After every step creditors in the ledger must be what the open
 * bills say. Needs Docker; skipped, not failed, without it.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class PayablesIntegrationTest {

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
    @Autowired ApService ap;
    @Autowired ApFacade facade;
    @Autowired ApCreditNoteService credits;
    @Autowired ApCancelledBillsReport report;
    @Autowired AccountingFacade accounting;

    final UUID t = UUID.randomUUID();
    final TenantId tenant = TenantId.of(t);
    final LocalDate today = LocalDate.now();
    UUID ann, ben, bank;

    @BeforeEach void aCompanyWithTwoPeople() {
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Zeta', ?, ?, 'ACTIVE')", t, t, "p" + t, t + "@example.com");
        ann = person("ann", "AP_MANAGE,AP_APPROVE,AP_PAY");
        ben = person("ben", "AP_MANAGE,AP_APPROVE,AP_PAY");
        accounting.getAccounts(tenant);   // the standard chart
        bank = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_bank_accounts (id, tenant_id, bank_name, account_name, account_number, account_type, account_id, active) SELECT ?, ?, 'FNB', 'Main', '1', 'CURRENT', id, TRUE FROM acc_accounts WHERE tenant_id = ? AND account_code = '1010'", bank, t, t);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("x", null, List.of(new SimpleGrantedAuthority("AP_APPROVE"))));
    }

    @AfterEach void signOut() { SecurityContextHolder.clearContext(); }

    private UUID person(String name, String permissions) {
        UUID u = UUID.randomUUID(), role = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, status) VALUES (?, ?, ?, '!', ?, 'X', 'ACTIVE')", u, t, name + u + "@example.com", name);
        jdbc.update("INSERT INTO roles (id, tenant_id, name) VALUES (?, ?, ?)", role, t, "R" + role);
        jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE name = ANY (string_to_array(?, ','))", role, permissions);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", u, role);
        return u;
    }

    private UUID bill(String supplier, String number) { return bill(supplier, number, today); }

    /** R100 and R15 VAT. */
    private UUID bill(String supplier, String number, LocalDate date) {
        return ap.createBill(tenant, ann, new CreateBillRequest(null, supplier, number, date, date.plusDays(30), "OTHER", "Stock", new BigDecimal("100"), new BigDecimal("15"), null, null, null, null, null)).id();
    }

    private UUID approved(String supplier, String number) { return approve(bill(supplier, number)); }
    private UUID approve(UUID id) { assertEquals("APPROVED", ap.approveBill(tenant, id, ben).status()); return id; }
    private UUID batch(UUID... bills) { return ap.createBatch(tenant, ann, new CreateBatchRequest(bank, "Run", today, List.of(bills))).id(); }
    private BillResponse cancelByTwo(UUID id) { ap.cancelBill(tenant, id, "Captured twice", ann); return ap.confirmCancel(tenant, id, ben); }
    private String status(UUID id) { return jdbc.queryForObject("SELECT status FROM ap_bills WHERE id = ?", String.class, id); }

    /** Credits less debits on an account. */
    private BigDecimal ledger(String account) {
        return jdbc.queryForObject("SELECT COALESCE(sum(l.credit_amount - l.debit_amount), 0) FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id JOIN acc_journal_entries e ON e.id = l.journal_entry_id "
                + "WHERE a.tenant_id = ? AND a.account_code = ? AND e.status IN ('POSTED', 'REVERSED') AND e.deleted_at IS NULL", BigDecimal.class, t, account);
    }

    private void creditorsAre(String amount) {
        assertEquals(0, new BigDecimal(amount).compareTo(ledger("2010")), "creditors in the ledger: " + ledger("2010"));
        assertEquals(0, new BigDecimal(amount).compareTo(ap.getSummary(tenant).totalOutstanding()), "open bills: " + ap.getSummary(tenant).totalOutstanding());
    }

    private int journals() { return jdbc.queryForObject("SELECT count(*) FROM acc_journal_entries WHERE tenant_id = ? AND status <> 'DRAFT' AND deleted_at IS NULL", Integer.class, t); }

    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    private List<Throwable> atTheSameTime(Runnable a, Runnable b) throws Exception {
        var gate = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        List<Future<Throwable>> running = new ArrayList<>();
        for (Runnable r : List.of(a, b)) running.add(pool.submit(() -> { gate.await(); try { r.run(); return null; } catch (Throwable x) { return x; } }));
        List<Throwable> failed = new ArrayList<>();
        for (var f : running) if (f.get() != null) failed.add(f.get());
        pool.shutdown();
        return failed;
    }

    // ── From other modules ───────────────────────────────────────────────────────

    @Test @DisplayName("A Supply Chain invoice becomes a bill without a link to a customer, once, and goes all the way to payment")
    void supplyChainInvoiceToPayment() {
        UUID supplier = UUID.randomUUID();
        jdbc.update("INSERT INTO sc_suppliers (id, tenant_id, name) VALUES (?, ?, 'Alpha')", supplier, t);
        UUID id = facade.createBillFromSupplyChainInvoice(tenant, supplier, "Alpha", "SINV-1", today, today.plusDays(30), new BigDecimal("100"), new BigDecimal("15"), ann).getId();
        assertEquals(id, facade.createBillFromSupplyChainInvoice(tenant, supplier, "Alpha", "SINV-1", today, today.plusDays(30), new BigDecimal("100"), new BigDecimal("15"), ann).getId());
        assertNull(ap.getBill(tenant, id).supplierId());
        creditorsAre("0");
        approve(id);
        creditorsAre("115");
        UUID batch = batch(id);
        ap.submitBatch(tenant, batch, ben);
        ap.confirmBatchPaid(tenant, batch, new ConfirmBatchPaidRequest("EFT 1"), ben);
        assertEquals("PAID", status(id));
        creditorsAre("0");
        refused("BILL_PAID", () -> ap.cancelBill(tenant, id, "Captured twice", ann));
    }

    @Test @DisplayName("Two fuel suppliers may use the same invoice number; the same supplier may not")
    void numbersFromOtherModules() {
        facade.createBillFromFuelInvoice(tenant, "Alpha", "ref-1", "FUEL-7", today, today, new BigDecimal("100"), BigDecimal.ZERO, ann);
        facade.createBillFromFuelInvoice(tenant, "Beta", "ref-2", "FUEL-7", today, today, new BigDecimal("100"), BigDecimal.ZERO, ann);
        refused("DUPLICATE_BILL", () -> facade.createBillFromFuelInvoice(tenant, "alpha", "ref-3", "fuel-7", today, today, new BigDecimal("100"), BigDecimal.ZERO, ann));
        bill("Gamma", "55");
        assertNull(facade.findPossibleDuplicateOfFuelInvoice(tenant, "Delta", "55", today, new BigDecimal("9")), "another supplier's number is not a duplicate");
        assertEquals("55", facade.findPossibleDuplicateOfFuelInvoice(tenant, "gamma", "5 5", today, new BigDecimal("9")).replace("5 5", "55"));
    }

    // ── Cancelling ───────────────────────────────────────────────────────────────

    @Test @DisplayName("Cancelling an approved bill takes its cost, VAT and creditor out of the ledger, once, with two people and a reason")
    void cancelAfterApproval() {
        UUID keep = approved("Alpha", "1"), id = approved("Alpha", "2");
        creditorsAre("230");
        refused("CANCEL_REASON_REQUIRED", () -> ap.cancelBill(tenant, id, " no ", ann));
        refused("CANCEL_NOT_ASKED", () -> ap.confirmCancel(tenant, id, ben));

        assertTrue(ap.cancelBill(tenant, id, "Captured twice", ann).cancelWaiting());
        creditorsAre("230");
        assertEquals("APPROVED", status(id));
        refused("CANCEL_WAITING", () -> ap.cancelBill(tenant, id, "Captured twice", ben));
        refused("CANCEL_WAITING", () -> ap.payBill(tenant, id, new PayBillRequest("x", bank), ben));
        refused("CANCEL_WAITING", () -> batch(id));
        refused("SAME_PERSON", () -> ap.confirmCancel(tenant, id, ann));

        BillResponse done = ap.confirmCancel(tenant, id, ben);
        assertEquals("CANCELLED", done.status());
        creditorsAre("115");
        assertEquals(0, new BigDecimal("-15").compareTo(ledger("1300")), "input VAT of the other bill only");
        assertEquals(0, new BigDecimal("-100").compareTo(ledger("5100")));
        var reversal = jdbc.queryForMap("SELECT source_key, reverses_entry_id, status, entry_date, description, posted_by FROM acc_journal_entries WHERE id = ?", done.cancelJournalId());
        assertEquals("ap:bill-cancelled:" + id, reversal.get("source_key"));
        assertEquals(done.journalEntryId(), reversal.get("reverses_entry_id"));
        assertEquals("POSTED", reversal.get("status"));
        assertEquals(ben, reversal.get("posted_by"));
        assertTrue(reversal.get("description").toString().endsWith("Captured twice"));

        int before = journals();
        refused("BILL_CANCELLED", () -> ap.confirmCancel(tenant, id, ben));
        refused("BILL_CANCELLED", () -> ap.cancelBill(tenant, id, "Captured twice", ann));
        refused("BILL_CANCELLED", () -> ap.approveBill(tenant, id, ben));
        assertEquals(before, journals());
        assertEquals("APPROVED", status(keep));
        assertTrue(report.list(tenant).isEmpty());
    }

    @Test @DisplayName("Two people who agree at the same moment reverse the journal once")
    void agreedTwiceAtOnce() throws Exception {
        UUID id = approved("Alpha", "1"), cas = person("cas", "AP_MANAGE,AP_APPROVE");
        ap.cancelBill(tenant, id, "Captured twice", ann);
        List<Throwable> failed = atTheSameTime(() -> ap.confirmCancel(tenant, id, ben), () -> ap.confirmCancel(tenant, id, cas));
        assertEquals(1, failed.size());
        assertEquals("BILL_CANCELLED", ((HandyFlowException) failed.get(0)).getErrorCode());
        assertEquals(2, journals());
        creditorsAre("0");
    }

    @Test @DisplayName("A bill that is not approved is cancelled at once, and approving it later from the inbox posts nothing")
    void cancelBeforeApproval() {
        UUID id = bill("Alpha", "1");
        assertEquals("CANCELLED", ap.cancelBill(tenant, id, "Wrong supplier", ann).status());
        ap.completeApprovalAndPostJournal(tenant, id);
        assertEquals("CANCELLED", status(id));
        assertEquals(0, journals());
    }

    @Test @DisplayName("Kept after all: the bill can be paid again")
    void keptAfterAll() {
        UUID id = approved("Alpha", "1");
        ap.cancelBill(tenant, id, "Captured twice", ann);
        assertFalse(ap.keepBill(tenant, id, ben).cancelWaiting());
        assertEquals("PAID", ap.payBill(tenant, id, new PayBillRequest("x", bank), ben).status());
        creditorsAre("0");
    }

    @Test @DisplayName("Somebody alone in the company may agree to their own request, and that is on record")
    void nobodyElse() {
        UUID id = approved("Alpha", "1");
        jdbc.update("UPDATE users SET status = 'INACTIVE' WHERE id = ?", ben);
        person("clerk", "AP_MANAGE");   // may ask, may not agree
        ap.cancelBill(tenant, id, "Captured twice", ann);
        assertEquals("CANCELLED", ap.confirmCancel(tenant, id, ann).status());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE tenant_id = ? AND actor_id = ? AND item_type = 'AP_CONFIRM_OWN_CANCELLATION'", Integer.class, t, ann));
    }

    @Test @DisplayName("Without a journal, as in a company without Accounting, cancelling still works and posts nothing")
    void withoutAccounting() {
        UUID id = approved("Alpha", "1");
        jdbc.update("UPDATE ap_bills SET journal_entry_id = NULL WHERE id = ?", id);
        int before = journals();
        BillResponse asked = ap.cancelBill(tenant, id, "Captured twice", ann);
        assertTrue(asked.cancelWaiting(), "approved is approved, also without a journal");
        assertNull(ap.confirmCancel(tenant, id, ben).cancelJournalId());
        assertEquals(before, journals());
    }

    @Test @DisplayName("A bill charged to a project: the cost goes on at approval and comes off once, also without Accounting")
    void projectCost() {
        UUID project = UUID.randomUUID(), line = UUID.randomUUID();
        jdbc.update("INSERT INTO projects (id, tenant_id, project_number, name) VALUES (?, ?, 'P1', 'Roof')", project, t);
        jdbc.update("INSERT INTO project_budget_lines (id, tenant_id, project_id, category, description, budgeted_amount) VALUES (?, ?, ?, 'MATERIALS', 'Sheets', 1000)", line, t, project);
        for (String number : List.of("1", "2")) {
            UUID id = bill("Alpha", number);
            jdbc.update("UPDATE ap_bills SET project_id = ?, project_budget_line_id = ? WHERE id = ?", project, line, id);
            approve(id);
            assertEquals(0, new BigDecimal("100").compareTo(jdbc.queryForObject("SELECT sum(amount) FROM project_cost_entries WHERE project_id = ?", BigDecimal.class, project)));
            if (number.equals("2")) jdbc.update("UPDATE ap_bills SET journal_entry_id = NULL WHERE id = ?", id);
            cancelByTwo(id);
            assertThrows(HandyFlowException.class, () -> ap.confirmCancel(tenant, id, ben));
            assertEquals(0, jdbc.queryForObject("SELECT sum(amount) FROM project_cost_entries WHERE project_id = ?", BigDecimal.class, project).signum());
        }
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM project_cost_entries WHERE project_id = ?", Integer.class, project));
    }

    @Test @DisplayName("Books closed: the reversal is dated today, in an open period, and the closed one keeps its numbers")
    void booksClosed() {
        LocalDate old = today.minusMonths(2);
        UUID id = approve(bill("Alpha", "1", old));
        jdbc.update("INSERT INTO acc_lock_dates (tenant_id, locked_through) VALUES (?, ?::date)", t, today.minusDays(20).toString());
        BillResponse done = cancelByTwo(id);
        assertEquals(today, jdbc.queryForObject("SELECT entry_date FROM acc_journal_entries WHERE id = ?", java.sql.Date.class, done.cancelJournalId()).toLocalDate());
        creditorsAre("0");

        UUID late = approved("Alpha", "2");
        ap.cancelBill(tenant, late, "Captured twice", ann);
        jdbc.update("UPDATE acc_lock_dates SET locked_through = ?::date WHERE tenant_id = ?", today.toString(), t);
        refused("PERIOD_LOCKED", () -> ap.confirmCancel(tenant, late, ben));
        assertEquals("APPROVED", status(late), "nothing half done");
        creditorsAre("115");
    }

    @Test @DisplayName("VAT already declared: refused with the way out; a bill without VAT may still be cancelled")
    void vatDeclared() {
        LocalDate old = today.minusMonths(3);
        UUID withVat = approve(bill("Alpha", "1", old));
        UUID without = ap.createBill(tenant, ann, new CreateBillRequest(null, "Alpha", "2", old, old, "OTHER", "Stock", new BigDecimal("100"), null, null, null, null, null, null)).id();
        approve(without);
        jdbc.update("INSERT INTO acc_vat_periods (tenant_id, period_start, period_end, status, closed_at) VALUES (?, ?::date, ?::date, 'CLOSED', now())", t, old.minusDays(10).toString(), old.plusDays(10).toString());
        refused("BILL_VAT_DECLARED", () -> ap.cancelBill(tenant, withVat, "Captured twice", ann));
        assertEquals("CANCELLED", cancelByTwo(without).status());
        creditorsAre("115");
    }

    @Test @DisplayName("Not while it is in a batch, has a credit note, or is part paid")
    void notWhileSomethingHangsOnIt() {
        UUID a = approved("Alpha", "1"), b = approved("Alpha", "2"), c = approved("Alpha", "3");
        UUID batch = batch(a);
        refused("BILL_IN_BATCH", () -> ap.cancelBill(tenant, a, "Captured twice", ann));
        ap.cancelBatch(tenant, batch);
        ap.cancelBill(tenant, a, "Captured twice", ann);

        ap.cancelBill(tenant, b, "Captured twice", ann);
        credits.create(tenant, new CreateApCreditNoteRequest("CN1", null, b, null, today, "Returned goods", new BigDecimal("10"), BigDecimal.ZERO), ann);
        refused("BILL_PART_SETTLED", () -> ap.confirmCancel(tenant, b, ben));   // a credit note came in between
        assertEquals("PARTIALLY_PAID", status(b));

        ap.payBill(tenant, c, new PayBillRequest("x", bank, new BigDecimal("15")), ben);
        refused("BILL_PART_SETTLED", () -> ap.cancelBill(tenant, c, "Captured twice", ann));
    }

    @Test @DisplayName("Reversed by hand in Accounting before: cancelling does not reverse it a second time")
    void reversedByHand() {
        UUID id = approved("Alpha", "1"), journal = ap.getBill(tenant, id).journalEntryId();
        accounting.reverseOnce(tenant, journal, "test:by-hand:" + id, "By hand", ben);
        assertEquals(0, ledger("2010").signum());
        cancelByTwo(id);
        creditorsAre("0");
        assertEquals(2, journals());
    }

    @Test @DisplayName("Another company's bill does not exist")
    void anotherCompany() {
        UUID id = approved("Alpha", "1");
        TenantId other = TenantId.of(UUID.randomUUID());
        assertThrows(ResourceNotFoundException.class, () -> ap.cancelBill(other, id, "Captured twice", ann));
        assertThrows(ResourceNotFoundException.class, () -> ap.confirmCancel(other, id, ben));
        assertThrows(ResourceNotFoundException.class, () -> ap.keepBill(other, id, ben));
        assertTrue(report.list(other).isEmpty());
    }

    // ── Batches ──────────────────────────────────────────────────────────────────

    @Test @DisplayName("A bill from a cancelled batch can be batched again, and cancelling the old batch once more does not let it go")
    void batchedAgain() {
        UUID id = approved("Alpha", "1"), first = batch(id);
        refused("BILL_IN_BATCH", () -> batch(id));
        ap.cancelBatch(tenant, first);
        UUID second = batch(id);
        refused("BATCH_CANCELLED", () -> ap.cancelBatch(tenant, first));
        assertEquals(second, ap.getBill(tenant, id).batchId());
        ap.submitBatch(tenant, second, ben);
        refused("BILL_IN_BATCH", () -> batch(id));
        ap.confirmBatchPaid(tenant, second, new ConfirmBatchPaidRequest("EFT"), ben);
        assertEquals("PAID", status(id));
        creditorsAre("0");
    }

    @Test @DisplayName("Two people batching one bill at the same moment: one batch gets it")
    void twoPeopleOneBill() throws Exception {
        UUID id = approved("Alpha", "1"), other = approved("Alpha", "2");
        List<Throwable> failed = atTheSameTime(() -> batch(id, other), () -> ap.createBatch(tenant, ben, new CreateBatchRequest(bank, "Run", today, List.of(other, id))));
        assertEquals(1, failed.size());
        assertEquals("BILL_IN_BATCH", ((HandyFlowException) failed.get(0)).getErrorCode());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ap_batch_items WHERE bill_id = ?", Integer.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ap_eft_batches WHERE tenant_id = ?", Integer.class, t));
    }

    // ── Numbers ──────────────────────────────────────────────────────────────────

    @Test @DisplayName("A number is unique for the supplier, ignoring capitals and spaces; a cancelled bill gives it back")
    void numbers() {
        UUID id = bill("Alpha Traders", "INV 1");
        bill("Beta", "INV 1");
        refused("DUPLICATE_BILL", () -> bill("alpha traders", "inv1"));
        UUID two = bill("Alpha Traders", "INV 2");
        refused("DUPLICATE_BILL", () -> ap.updateBill(tenant, two, new UpdateBillRequest(null, "inv 1", null, null, null, null, null, null, null), ann));
        ap.updateBill(tenant, two, new UpdateBillRequest(null, "INV 2 ", null, null, null, null, null, null, null), ann);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("UPDATE ap_bills SET bill_number = 'Inv1' WHERE id = ?", two), "the database holds the rule too");
        ap.cancelBill(tenant, id, "Wrong amount", ann);
        bill("Alpha Traders", "INV 1");
    }

    // ── The report ───────────────────────────────────────────────────────────────

    @Test @DisplayName("Bills cancelled the old way are listed with their correction, and nothing is posted")
    void cancelledTheOldWay() {
        UUID id = approved("Alpha", "1");
        jdbc.update("UPDATE ap_bills SET status = 'CANCELLED' WHERE id = ?", id);
        int before = journals();
        List<CancelledBillWithJournal> found = report.list(tenant);
        assertEquals(1, found.size());
        assertEquals("1", found.get(0).billNumber());
        assertFalse(found.get(0).vatDeclared());
        assertEquals(today, found.get(0).correctionDate());
        assertEquals(List.of("5100 0.00 100.00", "1300 0.00 15.00", "2010 115.00 0.00"),
                found.get(0).correction().stream().map(l -> l.accountCode() + " " + l.debit() + " " + l.credit()).toList());
        assertEquals(before, journals());
    }
}
