package za.co.handyflow.platform.legalpractice.application.internal;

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
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.legalpractice.dto.GenerateInvoiceRequest;
import za.co.handyflow.platform.legalpractice.dto.LpInvoiceResponse;
import za.co.handyflow.platform.legalpractice.dto.RecordInvoicePaymentRequest;
import za.co.handyflow.platform.legalpractice.dto.TransferToBusinessRequest;
import za.co.handyflow.platform.payrollbureau.application.internal.PayrollBureauService;
import za.co.handyflow.platform.payrollbureau.dto.RecordPayFeeNotePaymentRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What legal invoices do to the ledger, on a real database, with R1 000 + R150 VAT. Balances are debit minus credit. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class LpLedgerIntegrationTest {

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
    @Autowired AccountingFacade accounting;
    @Autowired LpBillingService billing;
    @Autowired LpPostingService posting;
    @Autowired LpAccountingPoster poster;
    @Autowired LpTrustTransactionService trust;
    @Autowired PayrollBureauService payroll;

    final LocalDate today = LocalDate.now();
    final UUID me = UUID.randomUUID();
    UUID t, client, bank, business;
    TenantId firm;

    @BeforeEach void aFirm() {
        t = tenant();
        firm = TenantId.of(t);
        accounting.getAccounts(firm);
        bank = bankAccount(t, "1010", "62000000001");
        business = bankAccount(t, "1020", "62000000002");
        client = client(t);
    }

    @Test @DisplayName("issue, part payment and full payment: debtors, income, VAT and bank; the trial balance is even after each")
    void issueAndPay() {
        on();
        var i = issue("1000.00");
        balances("1100=1150.00 2100=-150.00 4000=-1000.00");
        pay(i, "400.00", "k1");
        balances("1010=400.00 1100=750.00 2100=-150.00 4000=-1000.00");
        pay(i, "750.00", "k2");
        balances("1010=1150.00 1100=0.00 2100=-150.00 4000=-1000.00");
        assertEquals("PAID", billing.getInvoice(firm, i.id()).status());
        assertEquals(List.of("400.00 K1-ref EFT", "750.00 K2-ref EFT"), jdbc.queryForList("SELECT amount || ' ' || reference || ' ' || method FROM lp_invoice_payments WHERE invoice_id = ? ORDER BY amount", String.class, i.id()));
        assertEquals(today.minusDays(1), jdbc.queryForObject("SELECT max(entry_date) FROM acc_journal_entries WHERE tenant_id = ? AND source_key LIKE '%payment-received%'", LocalDate.class, t), "the day the money came in");
        agrees();
    }

    @Test @DisplayName("money from trust arrives in the business bank account; the trust account is nowhere in the ledger")
    void fromTrust() {
        on();
        jdbc.update("UPDATE lp_clients SET trust_balance = 5000 WHERE id = ?", client);
        var i = issue("1000.00");
        var request = new TransferToBusinessRequest(i.id(), null, new BigDecimal("1150.00"), today, null, null, "t1");
        var ok = new LpTrustTransactionService.TrustApproval(UUID.randomUUID(), me, "Partner");
        trust.transferToBusiness(firm, client, request, me, "Clerk", ok);
        trust.transferToBusiness(firm, client, request, me, "Clerk", ok);
        balances("1020=1150.00 1100=0.00 2100=-150.00 4000=-1000.00");
        assertEquals("3850.00", jdbc.queryForObject("SELECT trust_balance FROM lp_clients WHERE id = ?", BigDecimal.class, client).toPlainString());
        agrees();
    }

    @Test @DisplayName("the same request twice, also at the same moment, is one payment; the same key for another amount is refused")
    void twice() throws Exception {
        on();
        var i = issue("1000.00");
        pay(i, "400.00", "k1");
        pay(i, "400.00", "k1");
        assertEquals("IDEMPOTENCY_KEY_REUSED", refused(() -> pay(i, "401.00", "k1")));
        var go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(4)) {
            List<Future<?>> all = new java.util.ArrayList<>();
            for (int n = 0; n < 4; n++) all.add(pool.submit(() -> { go.await(); return pay(i, "100.00", "same"); }));
            go.countDown();
            for (var f : all) f.get();
        }
        balances("1010=500.00 1100=650.00 2100=-150.00 4000=-1000.00");
        agrees();
    }

    @Test @DisplayName("a missing account goes to the posting problems, and is posted once when the account is there")
    void missingAccount() {
        on();
        jdbc.update("UPDATE acc_accounts SET active = false WHERE tenant_id = ? AND account_code = '2100'", t);
        var i = issue("1000.00");
        balances("");
        assertEquals(List.of("legalpractice:invoice-issued:" + i.id()), problems());
        assertEquals(1, posting.get(firm).waiting());
        jdbc.update("UPDATE acc_accounts SET active = true WHERE tenant_id = ? AND account_code = '2100'", t);
        jdbc.update("UPDATE acc_bank_accounts SET account_id = NULL WHERE id = ?", bank);
        pay(i, "1150.00", "k1");
        assertEquals(2, problems().size());
        jdbc.update("UPDATE acc_bank_accounts SET account_id = (SELECT id FROM acc_accounts WHERE tenant_id = ? AND account_code = '1010') WHERE id = ?", t, bank);
        assertEquals(2, posting.catchUp(firm));
        assertEquals(0, posting.catchUp(firm));
        balances("1010=1150.00 1100=0.00 2100=-150.00 4000=-1000.00");
        assertEquals(List.of(), problems());
        assertEquals(0, posting.get(firm).waiting());
        agrees();
    }

    @Test @DisplayName("a firm without Accounting bills and is paid as always; nothing is posted and no bank account is asked for")
    void withoutAccounting() throws Exception {
        var field = LpAccountingPoster.class.getDeclaredField("seams");
        field.setAccessible(true);
        Object before = field.get(poster);
        field.set(poster, new za.co.handyflow.platform.billing.Seams(null, "accounting") {
            @Override public boolean skip(TenantId tenant, String target, String seam) { return tenant.getValue().equals(t); }
        });
        try {
            posting.change(firm, "ISSUE", null, me, "Me");
            var i = issue("1000.00");
            billing.recordPayment(firm, i.id(), new RecordInvoicePaymentRequest(new BigDecimal("1150.00"), null, today, null, null, "k1"), me, "Me");
            assertEquals("PAID", billing.getInvoice(firm, i.id()).status());
            balances("");
            assertEquals(List.of(), problems());
        } finally { field.set(poster, before); }
    }

    @Test @DisplayName("a write-off takes what is left out of debtors")
    void writeOff() {
        on();
        var i = issue("1000.00");
        pay(i, "150.00", "k1");
        billing.writeOff(firm, i.id());
        balances("1010=150.00 1100=0.00 2100=-150.00 4000=-1000.00 5230=1000.00");
        var draft = draft("50.00");
        billing.writeOff(firm, draft.id());
        balances("1010=150.00 1100=0.00 2100=-150.00 4000=-1000.00 5230=1000.00");
        agrees();
    }

    @Test @DisplayName("switching: no invoice is counted twice, off posts nothing, and the old entries never come back")
    void switching() {
        var paidBefore = issue("1000.00");
        pay(paidBefore, "400.00", "k1");
        var unpaid = issue("100.00");
        balances("1100=400.00 4000=-400.00");                       // the old, wrong entry
        on();
        balances("1100=515.00 2100=-15.00 4000=-500.00");           // the unpaid one is taken over, the paid one is not
        pay(paidBefore, "50.00", "k2");                             // no old entry any more, no half of a new one either
        balances("1100=515.00 2100=-15.00 4000=-500.00");
        assertEquals(1, posting.get(firm).toCorrect());

        posting.change(firm, "NONE", null, me, "Me");
        pay(unpaid, "115.00", "k3");
        var quiet = issue("10.00");
        balances("1100=515.00 2100=-15.00 4000=-500.00");
        assertEquals("POSTING_RULE", refused(() -> posting.change(firm, "OLD", null, me, "Me")));

        on();
        balances("1010=115.00 1100=411.50 2100=-16.50 4000=-510.00");
        assertEquals(List.of("ISSUE", "ISSUE", "OLD"), jdbc.queryForList("SELECT posting_rule FROM lp_invoices WHERE tenant_id = ? ORDER BY posting_rule", String.class, t));
        assertEquals("SENT", billing.getInvoice(firm, quiet.id()).status());
    }

    @Test @DisplayName("what a payment needs, and what is refused; another firm's records are not found")
    void refusals() {
        var i = issue("1000.00");
        assertEquals("BUSINESS_BANK_REQUIRED", refused(() -> posting.change(firm, "ISSUE", null, me, "Me")));
        on();
        assertEquals("BANK_ACCOUNT_REQUIRED", refused(() -> record(i, "1.00", null, today, "a")));
        assertEquals("PAYMENT_DATE_REQUIRED", refused(() -> record(i, "1.00", bank, null, "a")));
        assertEquals("PAYMENT_DATE", refused(() -> record(i, "1.00", bank, today.plusDays(1), "a")));
        assertEquals("IDEMPOTENCY_KEY_REQUIRED", refused(() -> record(i, "1.00", bank, today, " ")));
        assertEquals("PAYMENT_TOO_HIGH", refused(() -> record(i, "1150.01", bank, today, "a")));
        assertEquals("PAYMENT_AMOUNT", refused(() -> record(i, "0.001", bank, today, "a")));
        jdbc.update("INSERT INTO lp_profiles (id, tenant_id, firm_name, trust_account_number, created_at, updated_at) VALUES (gen_random_uuid(), ?, 'F', '6200 0000 001', now(), now())", t);
        assertEquals("TRUST_ACCOUNT", refused(() -> record(i, "1.00", bank, today, "a")));
        UUID other = tenant(), theirs = bankAccount(other, null, "1");
        assertThrows(ResourceNotFoundException.class, () -> record(i, "1.00", theirs, today, "a"));
        assertThrows(ResourceNotFoundException.class, () -> billing.recordPayment(TenantId.of(other), i.id(), new RecordInvoicePaymentRequest(BigDecimal.ONE, null, today, null, null, "a"), me, "Me"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM lp_invoice_payments WHERE invoice_id = ?", Integer.class, i.id()));
    }

    @Test @DisplayName("the report: old entries plus the proposed journal give the right balances")
    void report() throws Exception {
        var i = issue("1000.00");
        pay(i, "400.00", "k1");
        on();
        pay(i, "250.00", "k2");
        String sql = Files.readString(Path.of("../docs/legalpractice/LEGAL_WRONG_ENTRIES.sql"));
        String proposal = sql.substring(sql.indexOf("-- 3."), sql.indexOf("-- 4."));
        String name = jdbc.queryForObject("SELECT name FROM tenants WHERE id = ?", String.class, t);
        Map<String, BigDecimal> after = new TreeMap<>();
        jdbc.query(proposal.replace(";", ""), rs -> {
            if (!name.equals(rs.getString("company"))) return;
            BigDecimal d = rs.getBigDecimal("debit"), c = rs.getBigDecimal("credit");
            after.put(rs.getString("account").substring(0, 4), d != null ? d : c.negate());
        });
        assertEquals("{1100=100.00, 2100=-150.00, 4000=-600.00, BANK=650.00}", after.toString());
        now().forEach((account, amount) -> after.merge(account, amount, BigDecimal::add));
        assertEquals("{1100=500.00, 2100=-150.00, 4000=-1000.00, BANK=650.00}", after.toString());
    }

    @Test @DisplayName("Payroll Bureau: one payment, one journal, by the payment's own id; without a bank account it is a posting problem")
    void payrollPayments() {
        UUID c = UUID.randomUUID(), run = UUID.randomUUID(), note = UUID.randomUUID();
        jdbc.update("INSERT INTO pay_clients (id, tenant_id, trading_name) VALUES (?, ?, 'C')", c, t);
        jdbc.update("INSERT INTO pay_fee_notes (id, tenant_id, pay_client_id, invoice_number, invoice_date, due_date, subtotal, vat_amount, total, status) VALUES (?, ?, ?, ?, ?, ?, 1000, 150, 1150, 'SENT')", note, t, c, "F-" + run.toString().substring(0, 8), today, today);
        var request = new RecordPayFeeNotePaymentRequest(new BigDecimal("400.00"), today.minusDays(1), "EFT", null, bank, "p1");
        payroll.recordPayment(firm, note, request, me, "Me");
        payroll.recordPayment(firm, note, request, me, "Me");
        balances("1010=400.00 1100=-400.00");
        UUID payment = jdbc.queryForObject("SELECT id FROM pay_payments WHERE fee_note_id = ?", UUID.class, note);
        assertEquals("payrollbureau:payment-received:" + payment, jdbc.queryForObject("SELECT source_key FROM acc_journal_entries WHERE tenant_id = ?", String.class, t));
        payroll.recordPayment(firm, note, new RecordPayFeeNotePaymentRequest(new BigDecimal("50.00"), today, "EFT", null, null, "p2"), me, "Me");
        assertEquals(1, problems().size());
        balances("1010=400.00 1100=-400.00");
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private void on() { posting.change(firm, "ISSUE", business, me, "Me"); }

    private LpInvoiceResponse draft(String net) { return billing.generateInvoice(firm, new GenerateInvoiceRequest(client, null, null, null, new BigDecimal(net), today, "Advice", null, null)); }

    private LpInvoiceResponse issue(String net) { return billing.markSent(firm, draft(net).id()); }

    private LpInvoiceResponse pay(LpInvoiceResponse i, String amount, String key) { return record(i, amount, bank, today.minusDays(1), key); }

    private LpInvoiceResponse record(LpInvoiceResponse i, String amount, UUID account, LocalDate day, String key) {
        return billing.recordPayment(firm, i.id(), new RecordInvoicePaymentRequest(new BigDecimal(amount), account, day, "EFT", key.toUpperCase() + "-ref", key), me, "Me");
    }

    private static String refused(org.junit.jupiter.api.function.Executable e) { return assertThrows(HandyFlowException.class, e).getErrorCode(); }

    private List<String> problems() { return jdbc.queryForList("SELECT source_key FROM acc_posting_failures WHERE tenant_id = ? AND status = 'OPEN' ORDER BY first_failed_at", String.class, t); }

    private Map<String, BigDecimal> now() {
        Map<String, BigDecimal> m = new TreeMap<>();
        jdbc.query("SELECT a.account_code, sum(COALESCE(l.debit_amount, 0) - COALESCE(l.credit_amount, 0)) FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id "
                + "JOIN acc_journal_entries e ON e.id = l.journal_entry_id WHERE e.tenant_id = ? AND e.status = 'POSTED' GROUP BY 1", rs -> { m.put(rs.getString(1), rs.getBigDecimal(2)); }, t);
        return m;
    }

    private void balances(String expected) {
        var now = now();
        assertEquals(expected, String.join(" ", now.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList()));
        assertEquals(0, now.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).signum(), "the trial balance is even");
    }

    /** Debtors is what is unpaid on issued invoices, and 2100 is the VAT on issued invoices. */
    private void agrees() {
        BigDecimal unpaid = jdbc.queryForObject("SELECT COALESCE(sum(total_amount - amount_paid), 0) FROM lp_invoices WHERE tenant_id = ? AND status IN ('SENT', 'PARTIALLY_PAID')", BigDecimal.class, t);
        BigDecimal vat = jdbc.queryForObject("SELECT COALESCE(sum(vat_amount), 0) FROM lp_invoices WHERE tenant_id = ? AND posting_rule IS NOT NULL", BigDecimal.class, t);
        assertTrue(now().get("1100").compareTo(unpaid) == 0 && now().get("2100").negate().compareTo(vat) == 0, now() + " unpaid=" + unpaid + " vat=" + vat);
    }

    private UUID tenant() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status, document_code) VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?)", id, id, "Firm " + id, "v" + id, id + "@e.com", "L" + id.toString().substring(0, 5).toUpperCase());
        return id;
    }

    private UUID client(UUID tenant) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO lp_clients (id, tenant_id, name, client_type, status, created_at, updated_at) VALUES (?, ?, 'C', 'INDIVIDUAL', 'ACTIVE', now(), now())", id, tenant);
        return id;
    }

    private UUID bankAccount(UUID tenant, String code, String number) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_bank_accounts (id, tenant_id, account_id, bank_name, account_name, account_number) VALUES (?, ?, (SELECT id FROM acc_accounts WHERE tenant_id = ? AND account_code = ?), 'Bank', 'Main', ?)", id, tenant, tenant, code, number);
        return id;
    }
}
