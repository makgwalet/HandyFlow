package za.co.handyflow.platform.payments;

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
import za.co.handyflow.platform.accounting.application.InvoicePayments;
import za.co.handyflow.platform.accounting.application.InvoicePayments.Overview;
import za.co.handyflow.platform.accounting.application.InvoicePayments.Payment;
import za.co.handyflow.platform.accounting.application.InvoicePayments.Received;
import za.co.handyflow.platform.bookkeeping.application.internal.BkBillingService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyCommissionInvoiceService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyTrustTransactionService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.trainingprovider.application.internal.TrainProvBillingService;
import za.co.handyflow.platform.warehousing.application.internal.WhseBillingService;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The same questions to every module that takes payments through {@link InvoicePayments}, on a real database. A new module goes on the list {@link Module}. The invoice is R99,99 (3 x R33,33);
 * balances are debit minus credit. Collections Agency joins once it is decided how commission that was kept back is booked. Needs Docker; skipped, not failed, without it.
 */
@SpringBootTest(properties = {"handyflow.payments.post-modules=bookkeeping,trainingprovider,warehousing", "handyflow.payments.reversal-second-person-above=50"})
@Testcontainers(disabledWithoutDocker = true)
class InvoicePaymentsIntegrationTest {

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

    private enum Module {
        BOOKKEEPING("bk_invoices", "bk_invoice_payments", "BOOKKEEPING_BILLING"), TRAINING("trainprov_invoices", "trainprov_invoice_payments", "TRAININGPROVIDER_ADMIN"),
        WAREHOUSING("whse_billing_invoices", "whse_invoice_payments", "WAREHOUSING_BILLING_APPROVE");
        final String invoices, payments, permission;
        Module(String invoices, String payments, String permission) { this.invoices = invoices; this.payments = payments; this.permission = permission; }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired AccountingFacade accounting;
    @Autowired BkBillingService bookkeeping;
    @Autowired TrainProvBillingService training;
    @Autowired WhseBillingService warehousing;
    @Autowired CollAgencyTrustTransactionService collections;
    @Autowired CollAgencyCommissionInvoiceService commission;
    @Autowired za.co.handyflow.platform.shared.SeparationOfDutiesChecker duties;
    @Autowired za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;
    @Autowired org.springframework.transaction.PlatformTransactionManager tm;

    final LocalDate today = LocalDate.now();
    final UUID me = UUID.randomUUID();
    UUID t, bank;
    TenantId tenant;

    @Test @DisplayName("invoice, part payment, payment: debtors in the ledger is what is still open, after every step")
    void invoiceAndPay() {
        for (Module m : Module.values()) {
            company();
            UUID i = bill(m);
            balances(m, "1100=99.99 4000=-99.99");
            pay(m, i, "40.00", bank, "a");
            balances(m, "1010=40.00 1100=59.99 4000=-99.99");
            assertEquals("PARTIAL", state(m, i));
            pay(m, i, "59.99", bank, "b");
            balances(m, "1010=99.99 1100=0.00 4000=-99.99");
            assertEquals("PAID", state(m, i));
            assertEquals(today.minusDays(1), jdbc.queryForObject("SELECT max(entry_date) FROM acc_journal_entries WHERE tenant_id = ? AND source_key LIKE '%:payment-received:%'", LocalDate.class, t), m + ": the day the money came in");
            assertEquals(List.of("POSTED", "POSTED"), view(m, i).payments().stream().map(Payment::ledger).toList());
        }
    }

    @Test @DisplayName("the same request twice, also at the same moment, is one payment; the same key for another amount is refused")
    void twice() throws Exception {
        for (Module m : Module.values()) {
            company();
            UUID i = bill(m);
            pay(m, i, "40.00", bank, "a");
            pay(m, i, "40.00", bank, "a");
            assertEquals("IDEMPOTENCY_KEY_REUSED", refused(() -> pay(m, i, "41.00", bank, "a")));
            var go = new CountDownLatch(1);
            try (var pool = Executors.newFixedThreadPool(4)) {
                List<Future<?>> all = new ArrayList<>();
                for (int n = 0; n < 4; n++) all.add(pool.submit(() -> { go.await(); pay(m, i, "10.00", bank, "same"); return null; }));
                go.countDown();
                for (var f : all) f.get();
            }
            balances(m, "1010=50.00 1100=49.99 4000=-99.99");
        }
    }

    @Test @DisplayName("a reversal needs a reason and posts the opposite; above the limit a second person approves it")
    void reversal() {
        for (Module m : Module.values()) {
            company();
            UUID i = bill(m), other = colleague(m);
            pay(m, i, "40.00", bank, "small");
            UUID small = only(m, i).id();
            assertEquals("REVERSAL_REASON", refused(() -> reverse(m, i, small, "oops", me)));
            reverse(m, i, small, "Bounced at the bank", me);
            balances(m, "1010=0.00 1100=99.99 4000=-99.99");
            assertEquals("SENT", state(m, i));
            assertEquals("PAYMENT_REVERSED", refused(() -> reverse(m, i, small, "Bounced at the bank", me)));

            pay(m, i, "99.99", bank, "big");
            UUID big = view(m, i).payments().stream().filter(p -> p.reversedAt() == null).findFirst().orElseThrow().id();
            reverse(m, i, big, "Paid by another client", me);
            balances(m, "1010=99.99 1100=0.00 4000=-99.99");              // nothing yet
            assertEquals("PAID", state(m, i));
            assertEquals("SAME_PERSON", refused(() -> approve(m, i, big, me)));
            decline(m, i, big);
            assertEquals("NO_REVERSAL_WAITING", refused(() -> approve(m, i, big, other)));
            reverse(m, i, big, "Paid by another client", me);
            approve(m, i, big, other);
            balances(m, "1010=0.00 1100=99.99 4000=-99.99");
            assertEquals("SENT", state(m, i));
        }
    }

    @Test @DisplayName("without a bank account the payment is kept and is a posting problem; it is posted once the account is chosen, or closed when it is reversed")
    void noBankAccount() {
        for (Module m : Module.values()) {
            company();
            UUID i = bill(m);
            pay(m, i, "40.00", null, "a");
            balances(m, "1100=99.99 4000=-99.99", "59.99");
            assertEquals("PROBLEM", only(m, i).ledger());
            assertEquals(1, problems());
            assertEquals("BANK_ACCOUNT_REQUIRED", refused(() -> postAgain(m, i, only(m, i).id(), null)));
            postAgain(m, i, only(m, i).id(), bank);
            balances(m, "1010=40.00 1100=59.99 4000=-99.99");
            assertEquals(0, problems());
            assertEquals("PAYMENT_NOT_WAITING", refused(() -> postAgain(m, i, only(m, i).id(), bank)));

            pay(m, i, "10.00", null, "b");
            UUID second = view(m, i).payments().stream().filter(p -> "PROBLEM".equals(p.ledger())).findFirst().orElseThrow().id();
            reverse(m, i, second, "Recorded by mistake", me);
            assertEquals(0, problems());
            balances(m, "1010=40.00 1100=59.99 4000=-99.99");
        }
    }

    @Test @DisplayName("a company without Accounting, and a module that is not switched on: the payment is kept, nothing is posted, also not later")
    void nothingPosted() throws Exception {
        for (Module m : Module.values()) {
            company();
            UUID i = bill(m);
            seams(m, true);
            try {
                pay(m, i, "40.00", null, "a");
                assertEquals("NOT_POSTED", only(m, i).ledger());
                assertTrue(!view(m, i).posts());
            } finally { seams(m, false); }
            assertEquals("PARTIAL", state(m, i));
            assertEquals(0, problems());
            assertEquals("PAYMENT_NOT_WAITING", refused(() -> postAgain(m, i, only(m, i).id(), bank)));
            reverse(m, i, only(m, i).id(), "Recorded by mistake", me);
            balances(m, "1100=99.99 4000=-99.99");
            assertEquals("SENT", state(m, i));
        }
    }

    @Test @DisplayName("as delivered no module is switched on: the payment is a row and nothing is posted")
    void asDelivered() {
        company();
        UUID i = bill(Module.TRAINING);
        var off = new InvoicePayments(jdbc, accounting, duties, trail, tm, "", BigDecimal.ZERO);
        var biller = new InvoicePayments.Biller("trainingprovider", "Training invoice", "trainprov_invoices", "trainprov_invoice_payments", List.of("TRAININGPROVIDER_ADMIN"));
        off.record(tenant, biller, i, "T-1", new BigDecimal("99.99"), new Received(BigDecimal.TEN, today, bank, null, null, "a"), true, me, "Ann");
        assertEquals("NOT_POSTED", off.overview(tenant, biller, i, true).payments().get(0).ledger());
        assertEquals("1100=99.99 4000=-99.99", ledger());
    }

    @Test @DisplayName("what is refused; another company's invoice, payment and bank account are not found")
    void refusals() {
        for (Module m : Module.values()) {
            company();
            UUID i = bill(m), account = bank;
            pay(m, i, "9.99", bank, "a");
            UUID p = only(m, i).id();
            assertEquals("PAYMENT_TOO_HIGH", refused(() -> pay(m, i, "90.01", bank, "b")));
            assertEquals("PAYMENT_AMOUNT", refused(() -> pay(m, i, "0.001", bank, "b")));
            assertEquals("PAYMENT_DATE", refused(() -> pay(m, i, new Received(BigDecimal.ONE, today.plusDays(1), account, null, null, "b"))));
            assertEquals("IDEMPOTENCY_KEY_REQUIRED", refused(() -> pay(m, i, new Received(BigDecimal.ONE, today, account, null, null, " "))));
            jdbc.update("UPDATE " + m.invoices + " SET status = 'DRAFT' WHERE id = ?", i);
            assertEquals("INVOICE_NOT_PAYABLE", refused(() -> pay(m, i, "1.00", account, "b")));
            company();
            UUID theirs = bill(m);
            assertThrows(ResourceNotFoundException.class, () -> pay(m, i, "1.00", null, "b"));
            assertThrows(ResourceNotFoundException.class, () -> pay(m, theirs, "1.00", account, "b"));
            assertThrows(ResourceNotFoundException.class, () -> reverse(m, theirs, p, "Recorded by mistake", me));
            assertThrows(ResourceNotFoundException.class, () -> view(m, i));
        }
    }

    @Test @DisplayName("the report: old payments are found, money booked by hand is recognised, and the proposal puts debtors right")
    void report() throws Exception {
        for (Module m : Module.values()) {
            company();
            UUID plain = old(m), right = old(m), income = old(m), unsure = old(m);
            byHand(right, m, "1100", true);
            byHand(income, m, "4000", true);
            byHand(unsure, m, "4000", false);
            String name = jdbc.queryForObject("SELECT name FROM tenants WHERE id = ?", String.class, t), sql = Files.readString(Path.of("../docs/platform/PAYMENTS_NOT_POSTED.sql"));
            // The deposit names nobody and fits both invoices that no journal names, so a person must look at those two.
            assertEquals(List.of("ALREADY RIGHT", "BOOKED TO ANOTHER ACCOUNT", "CHECK FIRST", "CHECK FIRST"), rows(sql, "-- 2.", "-- 3.", name, "finding"), m.toString());
            jdbc.update("UPDATE acc_journal_entries SET status = 'DRAFT' WHERE tenant_id = ? AND description = 'Deposit'", t);
            assertEquals(List.of("ALREADY RIGHT", "BOOKED TO ANOTHER ACCOUNT", "NOT BOOKED", "NOT BOOKED"), rows(sql, "-- 2.", "-- 3.", name, "finding"), m.toString());
            // 4 invoices of R99,99. One is right; one sits in income twice; two were never booked.
            assertEquals(List.of("1100 Accounts Receivable -299.97", "4000 Revenue 99.99", "BANK: the account that received the money 199.98"), rows(sql, "-- 3.", "-- 4.", name, "account"), m.toString());
        }
    }

    @Test @DisplayName("Collections Agency is as it was: the payment is a total and nothing is posted")
    void collectionsWaits() {
        company();
        UUID c = UUID.randomUUID();
        jdbc.update("INSERT INTO collagency_clients (id, tenant_id, trading_name, trust_balance, commission_rate_pct, created_at, updated_at) VALUES (?, ?, 'C', 999.90, 10, now(), now())", c, t);
        UUID i = collections.processRemittance(tenant, c, today, null, null).invoice().getId();
        commission.recordPayment(tenant, i, new BigDecimal("99.99"));
        assertEquals("1100=99.99 4000=-99.99", ledger());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private void company() {
        t = UUID.randomUUID();
        tenant = TenantId.of(t);
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status, document_code) VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'ZETA')", t, t, "Firm " + t, "v" + t, t + "@example.com");
        accounting.getAccounts(tenant);
        bank = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_bank_accounts (id, tenant_id, account_id, bank_name, account_name, account_number) VALUES (?, ?, (SELECT id FROM acc_accounts WHERE tenant_id = ? AND account_code = '1010'), 'Bank', 'Main', '62000001')", bank, t, t);
    }

    /** Somebody else who holds the right that approves a reversal. */
    private UUID colleague(Module m) {
        UUID u = UUID.randomUUID(), role = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name) VALUES (?, ?, ?, 'x', 'Ben', 'B')", u, t, u + "@example.com");
        jdbc.update("INSERT INTO roles (id, tenant_id, name) VALUES (?, ?, 'Billing')", role, t);
        jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE name = ?", role, m.permission);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", u, role);
        return u;
    }

    private void pay(Module m, UUID i, String amount, UUID account, String key) { pay(m, i, new Received(new BigDecimal(amount), today.minusDays(1), account, "EFT", "ref", key)); }

    private void pay(Module m, UUID i, Received r) {
        switch (m) {
            case BOOKKEEPING -> bookkeeping.recordPayment(tenant, i, r, me, "Ann");
            case TRAINING -> training.recordPayment(tenant, i, r, me, "Ann");
            case WAREHOUSING -> warehousing.recordPayment(tenant, i, r, me, "Ann");
        }
    }
    private void reverse(Module m, UUID i, UUID p, String why, UUID by) {
        switch (m) {
            case BOOKKEEPING -> bookkeeping.reversePayment(tenant, i, p, why, by, "Ann");
            case TRAINING -> training.reversePayment(tenant, i, p, why, by, "Ann");
            case WAREHOUSING -> warehousing.reversePayment(tenant, i, p, why, by, "Ann");
        }
    }
    private void approve(Module m, UUID i, UUID p, UUID by) {
        switch (m) {
            case BOOKKEEPING -> bookkeeping.approveReversal(tenant, i, p, by, "Ben");
            case TRAINING -> training.approveReversal(tenant, i, p, by, "Ben");
            case WAREHOUSING -> warehousing.approveReversal(tenant, i, p, by, "Ben");
        }
    }
    private void decline(Module m, UUID i, UUID p) {
        switch (m) {
            case BOOKKEEPING -> bookkeeping.declineReversal(tenant, i, p);
            case TRAINING -> training.declineReversal(tenant, i, p);
            case WAREHOUSING -> warehousing.declineReversal(tenant, i, p);
        }
    }
    private void postAgain(Module m, UUID i, UUID p, UUID account) {
        switch (m) {
            case BOOKKEEPING -> bookkeeping.postPaymentAgain(tenant, i, p, account);
            case TRAINING -> training.postPaymentAgain(tenant, i, p, account);
            case WAREHOUSING -> warehousing.postPaymentAgain(tenant, i, p, account);
        }
    }
    private Overview view(Module m, UUID i) {
        return switch (m) {
            case BOOKKEEPING -> bookkeeping.payments(tenant, i);
            case TRAINING -> training.payments(tenant, i);
            case WAREHOUSING -> warehousing.payments(tenant, i);
        };
    }
    private Payment only(Module m, UUID i) { return view(m, i).payments().get(0); }

    private void seams(Module m, boolean withoutAccounting) throws Exception {
        Object service = switch (m) { case BOOKKEEPING -> bookkeeping; case TRAINING -> training; case WAREHOUSING -> warehousing; };
        Object target = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(service);
        var field = target.getClass().getDeclaredField("seams");
        field.setAccessible(true);
        field.set(target, withoutAccounting ? new za.co.handyflow.platform.billing.Seams(null, "accounting") { @Override public boolean skip(TenantId tenant, String module, String seam) { return true; } } : null);
    }

    /** An invoice that was paid before payments were rows. */
    private UUID old(Module m) {
        UUID i = bill(m);
        jdbc.update("UPDATE " + m.invoices + " SET amount_paid = total, status = 'PAID' WHERE id = ?", i);
        return i;
    }

    private void byHand(UUID invoice, Module m, String otherSide, boolean named) {
        String number = jdbc.queryForObject("SELECT invoice_number FROM " + m.invoices + " WHERE id = ?", String.class, invoice);
        UUID e = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_journal_entries (id, tenant_id, entry_number, entry_date, description, reference, status, total_debit, total_credit) VALUES (?, ?, ?, ?, ?, ?, 'POSTED', 99.99, 99.99)",
                e, t, "H" + e.toString().substring(0, 8), today, named ? "EFT " + number : "Deposit", null);
        for (int n = 0; n < 2; n++) jdbc.update("INSERT INTO acc_journal_lines (id, tenant_id, journal_entry_id, account_id, debit_amount, credit_amount) VALUES (gen_random_uuid(), ?, ?, (SELECT id FROM acc_accounts WHERE tenant_id = ? AND account_code = ?), ?, ?)",
                t, e, t, n == 0 ? "1010" : otherSide, new BigDecimal(n == 0 ? "99.99" : "0"), new BigDecimal(n == 0 ? "0" : "99.99"));
    }

    private List<String> rows(String sql, String from, String to, String company, String column) {
        String one = sql.substring(sql.indexOf('\n', sql.indexOf(from)), sql.indexOf(to)).replace(";", "");
        List<String> out = new ArrayList<>();
        jdbc.query(one, rs -> { if (!company.equals(rs.getString("company"))) return;
            if (!"account".equals(column)) { out.add(rs.getString(column)); return; }
            BigDecimal d = rs.getBigDecimal("debit"), c = rs.getBigDecimal("credit");
            out.add(rs.getString(column) + " " + (d != null ? d : c.negate()));
        });
        java.util.Collections.sort(out);
        return out;
    }

    private static String refused(org.junit.jupiter.api.function.Executable e) { return assertThrows(HandyFlowException.class, e).getErrorCode(); }
    private String state(Module m, UUID i) { return jdbc.queryForObject("SELECT status FROM " + m.invoices + " WHERE id = ?", String.class, i); }
    private int problems() { return jdbc.queryForObject("SELECT count(*) FROM acc_posting_failures WHERE tenant_id = ? AND status = 'OPEN'", Integer.class, t); }

    private String ledger() {
        return String.join(" ", jdbc.queryForList("SELECT a.account_code || '=' || sum(COALESCE(l.debit_amount, 0) - COALESCE(l.credit_amount, 0)) FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id "
                + "JOIN acc_journal_entries e ON e.id = l.journal_entry_id WHERE e.tenant_id = ? AND e.status IN ('POSTED', 'REVERSED') GROUP BY a.account_code ORDER BY a.account_code", String.class, t));
    }

    /** Debtors is the open invoices. */
    private void balances(Module m, String expected) { balances(m, expected, null); }

    private void balances(Module m, String expected, String openInstead) {
        assertEquals(expected, ledger(), m.toString());
        BigDecimal even = jdbc.queryForObject("SELECT sum(COALESCE(l.debit_amount, 0) - COALESCE(l.credit_amount, 0)) FROM acc_journal_lines l JOIN acc_journal_entries e ON e.id = l.journal_entry_id WHERE e.tenant_id = ?", BigDecimal.class, t);
        assertEquals(0, even.signum(), m + ": the trial balance is even");
        String open = jdbc.queryForObject("SELECT sum(total - amount_paid) FROM " + m.invoices + " WHERE tenant_id = ?", BigDecimal.class, t).toPlainString();
        if (openInstead == null) assertTrue(expected.contains("1100=" + open + " "), m + ": open invoices are " + open + " and the ledger says " + expected); else assertEquals(openInstead, open);
    }

    private static String code(UUID id) { return "T" + id.toString().substring(0, 7).toUpperCase(); }

    /** Bills 3 x R33,33 in this module and sends it. */
    private UUID bill(Module m) {
        UUID c = UUID.randomUUID();
        BigDecimal net = new BigDecimal("99.99"), third = new BigDecimal("33.33");
        LocalDate from = today.minusDays(20);
        switch (m) {
            case BOOKKEEPING -> {
                jdbc.update("INSERT INTO bk_clients (id, tenant_id, client_code, trading_name) VALUES (?, ?, ?, 'C')", c, t, code(c));
                jdbc.update("INSERT INTO bk_service_agreements (id, tenant_id, client_id, billing_type, start_date, monthly_fee) VALUES (gen_random_uuid(), ?, ?, 'RETAINER', ?, ?)", t, c, from, net);
                UUID id = bookkeeping.generateInvoice(tenant, c, from, today, null).id();
                bookkeeping.sendInvoice(tenant, id);
                return id;
            }
            case TRAINING -> {
                UUID course = UUID.randomUUID(), session = UUID.randomUUID();
                jdbc.update("INSERT INTO trainprov_clients (id, tenant_id, client_code, trading_name) VALUES (?, ?, ?, 'C')", c, t, code(c));
                jdbc.update("INSERT INTO trainprov_courses (id, tenant_id, course_code, title, price_per_delegate) VALUES (?, ?, ?, 'First aid', ?)", course, t, code(course), third);
                jdbc.update("INSERT INTO trainprov_sessions (id, tenant_id, course_id, session_type, start_date, end_date) VALUES (?, ?, ?, 'PUBLIC', ?, ?)", session, t, course, from, from);
                for (int i = 0; i < 3; i++) {
                    UUID d = UUID.randomUUID();
                    jdbc.update("INSERT INTO trainprov_delegates (id, tenant_id, client_id, delegate_number, full_name) VALUES (?, ?, ?, ?, 'D')", d, t, c, code(d));
                    jdbc.update("INSERT INTO trainprov_enrollments (id, tenant_id, session_id, delegate_id, client_id) VALUES (gen_random_uuid(), ?, ?, ?, ?)", t, session, d, c);
                }
                UUID id = training.generateInvoice(tenant, c, today, null).getId();
                training.markSent(tenant, id);
                return id;
            }
            case WAREHOUSING -> {
                UUID store = UUID.randomUUID(), shelf = UUID.randomUUID(), item = UUID.randomUUID(), stock = UUID.randomUUID();
                jdbc.update("INSERT INTO whse_clients (id, tenant_id, trading_name, created_at, updated_at) VALUES (?, ?, 'C', now(), now())", c, t);
                jdbc.update("INSERT INTO whse_warehouses (id, tenant_id, code, name) VALUES (?, ?, ?, 'Main')", store, t, code(store));
                jdbc.update("INSERT INTO whse_locations (id, tenant_id, code, warehouse_id, created_at, updated_at) VALUES (?, ?, ?, ?, now(), now())", shelf, t, code(shelf), store);
                jdbc.update("INSERT INTO whse_items (id, tenant_id, client_id, sku, description, created_at, updated_at) VALUES (?, ?, ?, 'S1', 'Boxes', now(), now())", item, t, c);
                jdbc.update("INSERT INTO whse_inventory (id, tenant_id, client_id, item_id, location_id, qty_on_hand, created_at, updated_at) VALUES (?, ?, ?, ?, ?, 5, now(), now())", stock, t, c, item, shelf);
                for (int i = 1; i <= 3; i++) jdbc.update("INSERT INTO whse_storage_accruals (id, tenant_id, client_id, item_id, location_id, inventory_id, status, accrual_date, qty_on_hand, monthly_rate, rate_source, amount) "
                        + "VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'AVAILABLE', ?, 5, 1, 'CLIENT', ?)", t, c, item, shelf, stock, today.minusDays(i), third);
                UUID id = warehousing.generateInvoice(tenant, c, today, UUID.randomUUID(), null).getId();
                warehousing.approveInvoice(tenant, id, "Fine", me);
                return id;
            }
            default -> throw new IllegalStateException();
        }
    }
}
