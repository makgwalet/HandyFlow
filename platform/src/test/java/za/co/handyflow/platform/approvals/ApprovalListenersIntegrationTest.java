package za.co.handyflow.platform.approvals;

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
import za.co.handyflow.platform.ap.application.internal.ApCreditNoteService;
import za.co.handyflow.platform.ap.application.internal.ApService;
import za.co.handyflow.platform.expenses.application.internal.ExpensesService;
import za.co.handyflow.platform.fuel.application.internal.FuelPricingService;
import za.co.handyflow.platform.fuel.application.internal.FuelPurchasingService;
import za.co.handyflow.platform.fuel.application.internal.FuelRequisitionService;
import za.co.handyflow.platform.invoicing.application.internal.CreditNoteService;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What every listener of {@link ApprovalCompletedEvent} does with the same event twice, one after the other: the second time nothing changes. The event can come again after a restart
 * (spring.modulith.events.republish-outstanding-events-on-restart). Needs Docker; skipped, not failed, without it.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ApprovalListenersIntegrationTest {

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
    @Autowired ApService bills;
    @Autowired ApCreditNoteService supplierCredits;
    @Autowired ExpensesService expenses;
    @Autowired CreditNoteService creditNotes;
    @Autowired FuelPurchasingService fuelOrders;
    @Autowired FuelPricingService fuelPrices;
    @Autowired FuelRequisitionService fuelRequisitions;

    final LocalDate today = LocalDate.now();
    UUID t;
    TenantId tenant;

    @BeforeEach void aCompany() {
        t = UUID.randomUUID();
        tenant = TenantId.of(t);
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status, document_code) VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'ZETA')", t, t, "Firm " + t, "v" + t, t + "@example.com");
        accounting.getAccounts(tenant);
    }

    private interface Handle { void on(UUID id); }

    private void twice(String table, String statusColumn, UUID id, String expected, Handle handle) {
        handle.on(id);
        String once = row(table, id);
        assertEquals(expected, jdbc.queryForObject("SELECT " + statusColumn + " FROM " + table + " WHERE id = ?", String.class, id));
        handle.on(id);
        assertEquals(once, row(table, id), table);
    }

    /** The document and everything in the ledger and on invoices. */
    private String row(String table, UUID id) {
        return jdbc.queryForObject("SELECT x::text FROM " + table + " x WHERE id = ?", String.class, id)
                + jdbc.queryForObject("SELECT count(*) || ' ' || COALESCE(sum(total_debit), 0) FROM acc_journal_entries WHERE tenant_id = ?", String.class, t)
                + jdbc.queryForObject("SELECT COALESCE(string_agg(i::text, ','), '') FROM invoices i WHERE tenant_id = ?", String.class, t);
    }

    private UUID bill(String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_bills (id, tenant_id, supplier_name, bill_number, bill_date, due_date, category, description, amount, total_amount, status) VALUES (?, ?, 'S', ?, ?, ?, 'RENT', 'Rent', 100, 100, ?)", id, t, id.toString().substring(0, 8), today, today, status);
        return id;
    }

    @Test @DisplayName("Payables: supplier bills and supplier credit notes")
    void payables() {
        twice("ap_bills", "status", bill("SECOND_APPROVAL"), "APPROVED", id -> bills.completeApprovalAndPostJournal(tenant, id));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM acc_journal_entries WHERE tenant_id = ?", Integer.class, t));
        UUID late = bill("SECOND_APPROVAL");   // the bill's request is not the rejected one any more
        twice("ap_bills", "status", late, "SECOND_APPROVAL", id -> bills.rejectBillFromEngine(tenant, id));
        jdbc.update("INSERT INTO approval_requests (id, tenant_id, module, entity_type, entity_id, status, submitted_by, submitted_at) VALUES (gen_random_uuid(), ?, 'ap', 'BILL', ?, 'REJECTED', gen_random_uuid(), now())", t, late);
        twice("ap_bills", "status", late, "REJECTED", id -> bills.rejectBillFromEngine(tenant, id));
        for (String to : new String[]{"ISSUED", "REJECTED"}) {
            UUID on = bill("APPROVED"), cn = UUID.randomUUID();
            jdbc.update("INSERT INTO ap_credit_notes (id, tenant_id, credit_note_number, supplier_name, credit_date, reason, amount, total_amount, status, bill_id) VALUES (?, ?, ?, 'S', ?, 'Broken', 40, 40, 'PENDING_APPROVAL', ?)", cn, t, cn.toString().substring(0, 8), today, on);
            twice("ap_credit_notes", "status", cn, to, id -> { if (to.equals("ISSUED")) supplierCredits.completeApproval(tenant, id, null); else supplierCredits.rejectFromEngine(tenant, id, null, "No"); });
        }
    }

    @Test @DisplayName("Expenses: claims")
    void claims() {
        for (String to : new String[]{"APPROVED", "REJECTED"}) {
            UUID claim = UUID.randomUUID();
            jdbc.update("INSERT INTO expense_claims (id, tenant_id, claim_number, employee_name, claim_date, category, description, amount, status) VALUES (?, ?, ?, 'E', ?, 'MEALS', 'Lunch', 50, 'PENDING')", claim, t, claim.toString().substring(0, 8), today);
            twice("expense_claims", "status", claim, to, id -> { if (to.equals("APPROVED")) expenses.completeApproval(tenant, id, null); else expenses.rejectFromEngine(tenant, id, null, "No"); });
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM acc_journal_entries WHERE tenant_id = ?", Integer.class, t));
    }

    @Test @DisplayName("Invoicing: customer credit notes")
    void customerCreditNotes() {
        UUID invoice = UUID.randomUUID();
        jdbc.update("INSERT INTO invoices (id, tenant_id, invoice_number, status, subtotal, vat_total, total) VALUES (?, ?, 'I-1', 'ISSUED', 100, 0, 100)", invoice, t);
        for (String to : new String[]{"ISSUED", "REJECTED"}) {
            UUID cn = UUID.randomUUID();
            jdbc.update("INSERT INTO credit_notes (id, tenant_id, invoice_id, credit_note_number, reason, status, subtotal, vat_total, total) VALUES (?, ?, ?, ?, 'OTHER', 'PENDING_APPROVAL', 30, 0, 30)", cn, t, invoice, cn.toString().substring(0, 8));
            twice("credit_notes", "status", cn, to, id -> { if (to.equals("ISSUED")) creditNotes.completeApproval(tenant, id, null); else creditNotes.rejectFromEngine(tenant, id, null, "No"); });
        }
        assertTrue(jdbc.queryForObject("SELECT total - credited_amount FROM invoices WHERE id = ?", java.math.BigDecimal.class, invoice).compareTo(new java.math.BigDecimal("70")) == 0);
    }

    @Test @DisplayName("Fuel: purchase orders, prices and requisitions")
    void fuel() {
        for (String outcome : new String[]{"APPROVED", "REJECTED"}) {
            boolean yes = outcome.equals("APPROVED");
            UUID po = UUID.randomUUID(), price = UUID.randomUUID(), req = UUID.randomUUID(), supplier = UUID.randomUUID();
            jdbc.update("INSERT INTO fuel_purchase_orders (id, tenant_id, po_number, supplier_id, fuel_type, litres_ordered, price_per_litre, status) VALUES (?, ?, ?, ?, 'DIESEL', 10, 20, 'PENDING_APPROVAL')", po, t, po.toString().substring(0, 8), supplier);
            jdbc.update("INSERT INTO fuel_prices (id, tenant_id, fuel_type, price_per_litre, valid_from, approval_status) VALUES (?, ?, 'DIESEL', 20, ?, 'PENDING_APPROVAL')", price, t, today);
            jdbc.update("INSERT INTO fuel_purchase_requisitions (id, tenant_id, req_number, fuel_type, litres, reason, status) VALUES (?, ?, ?, 'DIESEL', 10, 'Low', 'PENDING_APPROVAL')", req, t, req.toString().substring(0, 8));
            twice("fuel_purchase_orders", "status", po, yes ? "ORDERED" : "DRAFT", id -> fuelOrders.applyApprovalOutcome(tenant, id, outcome));
            twice("fuel_prices", "approval_status", price, outcome, id -> fuelPrices.applyApprovalOutcome(tenant, id, outcome));
            twice("fuel_purchase_requisitions", "status", req, yes ? "APPROVED" : "DRAFT", id -> fuelRequisitions.applyApprovalOutcome(tenant, id, outcome));
        }
    }
}
