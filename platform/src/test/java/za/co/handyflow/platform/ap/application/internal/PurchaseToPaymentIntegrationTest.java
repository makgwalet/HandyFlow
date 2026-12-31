package za.co.handyflow.platform.ap.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import za.co.handyflow.platform.ap.dto.ConfirmBatchPaidRequest;
import za.co.handyflow.platform.ap.dto.CreateBatchRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.internal.ScInvoicePaymentSync;
import za.co.handyflow.platform.supplychain.application.internal.ScmService;
import za.co.handyflow.platform.supplychain.dto.AddPoLineRequest;
import za.co.handyflow.platform.supplychain.dto.CreateGoodsReceiptRequest;
import za.co.handyflow.platform.supplychain.dto.CreateLocationRequest;
import za.co.handyflow.platform.supplychain.dto.CreatePurchaseOrderRequest;
import za.co.handyflow.platform.supplychain.dto.CreateSupplierInvoiceRequest;
import za.co.handyflow.platform.supplychain.dto.PostGrLineRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** From a purchase order to the payment of its bill, through every real service on the way. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class PurchaseToPaymentIntegrationTest {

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
    @Autowired ScmService scm;
    @Autowired ApService ap;
    @Autowired ScInvoicePaymentSync sync;
    @Autowired AccountingFacade accounting;

    final UUID t = UUID.randomUUID(), supplier = UUID.randomUUID(), bank = UUID.randomUUID();
    final TenantId tenant = TenantId.of(t);
    final LocalDate today = LocalDate.now();
    UUID ann, ben;

    @BeforeEach void aCompany() {
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Zeta', ?, ?, 'ACTIVE')", t, t, "q" + t, t + "@example.com");
        ann = person("ann");
        ben = person("ben");
        jdbc.update("INSERT INTO sc_suppliers (id, tenant_id, name) VALUES (?, ?, 'Alpha')", supplier, t);
        accounting.getAccounts(tenant);
        jdbc.update("INSERT INTO acc_bank_accounts (id, tenant_id, bank_name, account_name, account_number, account_type, account_id, active) SELECT ?, ?, 'FNB', 'Main', '1', 'CURRENT', id, TRUE FROM acc_accounts WHERE tenant_id = ? AND account_code = '1010'", bank, t, t);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("x", null, Stream.of("AP_APPROVE", "SCM_ADMIN", "SCM_WRITE", "SCM_INVOICE").map(SimpleGrantedAuthority::new).toList()));
    }

    @AfterEach void signOut() { SecurityContextHolder.clearContext(); }

    private UUID person(String name) {
        UUID u = UUID.randomUUID(), role = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, status) VALUES (?, ?, ?, '!', ?, 'X', 'ACTIVE')", u, t, name + u + "@example.com", name);
        jdbc.update("INSERT INTO roles (id, tenant_id, name) VALUES (?, ?, ?)", role, t, "R" + role);
        jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE name LIKE 'AP\\_%' OR name LIKE 'SCM\\_%'", role);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", u, role);
        return u;
    }

    /** Ten tyres at R100, ordered, approved and received. */
    private UUID received() {
        UUID store = scm.createLocation(tenant, new CreateLocationRequest("Main store", "WAREHOUSE", null, true)).getId();
        UUID po = scm.createPurchaseOrder(tenant, ann, "Ann", new CreatePurchaseOrderRequest(supplier, store, today, today.plusDays(7), "ZAR", null, null, null)).getId();
        scm.addPurchaseOrderLine(tenant, po, line());
        scm.submitForApproval(tenant, po);
        scm.approvePurchaseOrder(tenant, po, ben, "Ben");
        scm.markSent(tenant, po);
        UUID receipt = scm.createGoodsReceipt(tenant, ann, "Ann", new CreateGoodsReceiptRequest(po, store, "DN1", today, null)).getId();
        UUID poLine = scm.getPurchaseOrderLines(tenant, po).get(0).getId();
        scm.postGoodsReceipt(tenant, receipt, ann, "Ann", List.of(receive(poLine)));
        return po;
    }

    private UUID invoice(UUID po, String ref, String subtotal, String vat) {
        UUID poLine = scm.getPurchaseOrderLines(tenant, po).get(0).getId();
        BigDecimal ex = new BigDecimal(subtotal), v = new BigDecimal(vat);
        return scm.createSupplierInvoice(tenant, new CreateSupplierInvoiceRequest(supplier, po, null, ref, today, today.plusDays(30), "ZAR", ex, v, ex.add(v), null, null, null, null,
                List.of(new CreateSupplierInvoiceRequest.InvoiceLineRequest(poLine, "Tyre", BigDecimal.TEN, ex.divide(BigDecimal.TEN), new BigDecimal("15"))))).getId();
    }

    private UUID billOf(UUID invoice) { return jdbc.queryForObject("SELECT ap_bill_id FROM sc_supplier_invoices WHERE id = ?", UUID.class, invoice); }
    private String invoiceStatus(UUID invoice) { return jdbc.queryForObject("SELECT status FROM sc_supplier_invoices WHERE id = ?", String.class, invoice); }

    private void creditorsAre(String amount) {
        BigDecimal ledger = jdbc.queryForObject("SELECT COALESCE(sum(l.credit_amount - l.debit_amount), 0) FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id JOIN acc_journal_entries e ON e.id = l.journal_entry_id "
                + "WHERE a.tenant_id = ? AND a.account_code = '2010' AND e.status IN ('POSTED', 'REVERSED') AND e.deleted_at IS NULL", BigDecimal.class, t);
        assertEquals(0, new BigDecimal(amount).compareTo(ledger), "creditors in the ledger: " + ledger);
        assertEquals(0, ledger.compareTo(ap.getSummary(tenant).totalOutstanding()), "open bills: " + ap.getSummary(tenant).totalOutstanding());
    }

    @Test @DisplayName("Order, receipt, match, approval, bill, batch, payment: at every step creditors in the ledger are the open bills")
    void theWholeWay() {
        UUID po = received(), invoice = invoice(po, "A-1", "1000", "150");
        assertEquals("MATCHED", jdbc.queryForObject("SELECT match_status FROM sc_supplier_invoices WHERE id = ?", String.class, invoice));
        scm.approveSupplierInvoice(tenant, invoice, ben, "Ben");
        UUID bill = billOf(invoice);
        assertNotNull(bill);
        creditorsAre("0");
        ap.approveBill(tenant, bill, ann);
        creditorsAre("1150");
        UUID batch = ap.createBatch(tenant, ann, new CreateBatchRequest(bank, "Run", today, List.of(bill))).id();
        ap.submitBatch(tenant, batch, ben);
        ap.confirmBatchPaid(tenant, batch, new ConfirmBatchPaidRequest("EFT 1"), ann);
        creditorsAre("0");
        assertEquals("PAID", ap.getBill(tenant, bill).status());
        sync.syncNow(tenant);
        assertEquals("PAID", invoiceStatus(invoice));
    }

    @Test @DisplayName("An invoice approved in spite of a dispute becomes a bill as well; with the bill cancelled, the invoice can be cancelled")
    void disputeAndCancel() {
        UUID po = received(), invoice = invoice(po, "A-2", "1500", "225");
        assertEquals("DISPUTED", invoiceStatus(invoice));
        scm.overrideDisputedInvoice(tenant, invoice, ben, "Ben", "Price rise agreed with the supplier");
        UUID bill = billOf(invoice);
        ap.approveBill(tenant, bill, ann);
        creditorsAre("1725");
        assertEquals("ALREADY_HANDED_OFF", assertThrows(HandyFlowException.class, () -> scm.cancelSupplierInvoice(tenant, invoice, "Wrong price after all")).getErrorCode());
        ap.cancelBill(tenant, bill, "Wrong price after all", ann);
        ap.confirmCancel(tenant, bill, ben);
        creditorsAre("0");
        scm.cancelSupplierInvoice(tenant, invoice, "Wrong price after all");
        assertEquals("CANCELLED", invoiceStatus(invoice));
        UUID again = invoice(po, "A-2", "1000", "150");
        scm.approveSupplierInvoice(tenant, again, ben, "Ben");
        assertNotEquals(bill, billOf(again));
    }

    private static AddPoLineRequest line() { return new AddPoLineRequest("Tyre", null, BigDecimal.TEN, new BigDecimal("100"), new BigDecimal("15"), null); }
    private static PostGrLineRequest receive(UUID poLine) { return new PostGrLineRequest(poLine, null, "Tyre", BigDecimal.TEN, null, null, null, null, null, null); }
}
