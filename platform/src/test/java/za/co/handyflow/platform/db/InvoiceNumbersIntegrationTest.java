package za.co.handyflow.platform.db;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyTrustTransactionService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditInvestigationService;
import za.co.handyflow.platform.legalpractice.application.internal.LpBillingService;
import za.co.handyflow.platform.legalpractice.dto.GenerateInvoiceRequest;
import za.co.handyflow.platform.payrollbureau.application.internal.PayCorrectionService;
import za.co.handyflow.platform.payrollbureau.application.internal.PayrollBureauService;
import za.co.handyflow.platform.payrollbureau.dto.CreatePayFeeNoteRequest;
import za.co.handyflow.platform.payrollbureau.dto.PayCorrectionDtos.RaiseRequest;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyService;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.warehousing.application.internal.WhseBillingService;
import za.co.handyflow.platform.warehousing.application.internal.WhseCycleCountService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** One series of invoice numbers for each company, against a real database, also when many people invoice at once. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class InvoiceNumbersIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "60");   // fifty invoices at once, and each asks for its number on a second connection
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired RecruitmentAgencyService agency;
    @Autowired PayrollBureauService bureau;
    @Autowired LpBillingService firm;
    @Autowired CollAgencyTrustTransactionService collectors;
    @Autowired PayCorrectionService corrections;
    @Autowired AuditInvestigationService investigations;
    @Autowired WhseCycleCountService counts;
    @Autowired WhseBillingService warehouse;
    @Autowired AccountingFacade accounting;

    final LocalDate today = LocalDate.now();
    final BigDecimal hundred = new BigDecimal("100.00");
    UUID t;
    String code;

    @BeforeEach void aCompany() { t = company("ZETA"); code = "ZETA"; }

    @AfterEach void signOut() { SecurityContextHolder.clearContext(); TenantContext.clear(); }

    /** The code goes in front of each number. Two companies can have the same one: old companies got theirs without a check. */
    private UUID company(String documentCode) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status, document_code) VALUES (?, ?, 'Zeta', ?, ?, 'ACTIVE', ?)", id, id, "n" + id, id + "@example.com", documentCode);
        accounting.getAccounts(TenantId.of(id));   // the standard chart
        return id;
    }

    // ── an invoice in each module ────────────────────────────────────────────────

    private UUID agencyClient(UUID company) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO reca_agency_clients (id, tenant_id, trading_name) VALUES (?, ?, 'Client')", id, company);
        return id;
    }

    private String agencyInvoice(UUID company, UUID client) {
        return agency.issueTempInvoice(TenantId.of(company), client, "Temp hours", hundred, today, today.plusDays(30), false, null).invoiceNumber();
    }

    private UUID bureauClient() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO pay_clients (id, tenant_id, trading_name, per_employee_fee) VALUES (?, ?, 'Client', 50)", id, t);
        return id;
    }

    private UUID finalisedRun(UUID client) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO pay_runs (id, tenant_id, pay_client_id, pay_run_number, period_start, period_end, pay_date, tax_year, status, employee_count) VALUES (?, ?, ?, ?, ?, ?, ?, 2027, 'FINALISED', 2)",
                id, t, client, "R" + id.toString().substring(0, 8), today, today, today);
        return id;
    }

    private String feeNote(UUID client, UUID run) { return bureau.generateFeeNote(TenantId.of(t), client, new CreatePayFeeNoteRequest(run, today, today.plusDays(30), false, null)).invoiceNumber(); }

    private UUID firmClient() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO lp_clients (id, tenant_id, name, client_type, status, created_at, updated_at) VALUES (?, ?, 'Client', 'INDIVIDUAL', 'ACTIVE', now(), now())", id, t);
        return id;
    }

    private String firmInvoice(UUID client) {
        return firm.generateInvoice(TenantId.of(t), new GenerateInvoiceRequest(client, null, null, null, hundred, today.plusDays(30), "Advice", null, null)).invoiceNumber();
    }

    private UUID creditor() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO collagency_clients (id, tenant_id, trading_name, trust_balance, commission_rate_pct, created_at, updated_at) VALUES (?, ?, 'Creditor', 1000, 10, now(), now())", id, t);
        return id;
    }

    private String warehouseInvoice() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO whse_clients (id, tenant_id, trading_name, created_at, updated_at) VALUES (?, ?, 'Owner', now(), now())", id, t);
        return warehouse.generateInvoice(TenantId.of(t), id, today).getInvoiceNumber();
    }

    private String remit(UUID client) { return collectors.processRemittance(TenantId.of(t), client, today, null, null).invoice().getInvoiceNumber(); }

    // ── the rules ────────────────────────────────────────────────────────────────

    @Test @DisplayName("Two clients of one company get two numbers, in every module")
    void twoClientsTwoNumbers() {
        assertEquals(List.of("ZETA-RAI-00001", "ZETA-RAI-00002"), List.of(agencyInvoice(t, agencyClient(t)), agencyInvoice(t, agencyClient(t))));
        UUID a = bureauClient(), b = bureauClient();
        assertEquals(List.of("ZETA-PFN-00001", "ZETA-PFN-00002"), List.of(feeNote(a, finalisedRun(a)), feeNote(b, finalisedRun(b))));
        assertEquals(List.of("ZETA-LPINV-00001", "ZETA-LPINV-00002"), List.of(firmInvoice(firmClient()), firmInvoice(firmClient())));
        assertEquals(List.of("ZETA-CI-00001", "ZETA-CI-00002"), List.of(remit(creditor()), remit(creditor())));
        assertEquals(List.of("ZETA-WHI-00001", "ZETA-WHI-00002"), List.of(warehouseInvoice(), warehouseInvoice()));
    }

    @Test @DisplayName("Two companies with the same prefix each keep their own numbers, and both can use the same one")
    void twoCompaniesWithTheSamePrefix() {
        UUID other = company("ZETA");
        assertEquals("ZETA-RAI-00001", agencyInvoice(t, agencyClient(t)));
        assertEquals("ZETA-RAI-00001", agencyInvoice(other, agencyClient(other)));
        assertEquals("ZETA-RAI-00002", agencyInvoice(t, agencyClient(t)));
    }

    @Test @DisplayName("Fifty invoices at the same moment get fifty numbers without a gap")
    void fiftyAtOnce() throws Exception {
        List<UUID> clients = List.of(agencyClient(t), agencyClient(t));
        assertEquals(numbers("ZETA-RAI-%05d", 50), atOnce(50, i -> agencyInvoice(t, clients.get(i % 2))));
        UUID firmClient = firmClient();
        assertEquals(numbers("ZETA-LPINV-%05d", 50), atOnce(50, i -> firmInvoice(firmClient)));
        UUID a = bureauClient();
        List<UUID> runs = IntStream.range(0, 50).mapToObj(i -> finalisedRun(a)).toList();
        assertEquals(numbers("ZETA-PFN-%05d", 50), atOnce(50, i -> feeNote(a, runs.get(i))));
    }

    @Test @DisplayName("A company without a code gets one, once, when its first ten invoices are made together")
    void theFirstInvoicesOfACompanyWithoutACode() throws Exception {
        UUID fresh = company(null), client = agencyClient(fresh);
        List<String> made = atOnce(10, i -> agencyInvoice(fresh, client));
        String own = jdbc.queryForObject("SELECT document_code FROM tenants WHERE id = ?", String.class, fresh);
        assertEquals(numbers(own + "-RAI-%05d", 10), made);
    }

    @Test @DisplayName("A cancelled fee note keeps its number, and billing the run again takes the next one")
    void aCancelledInvoiceKeepsItsNumber() {
        UUID client = bureauClient(), run = finalisedRun(client);
        String first = feeNote(client, run);
        UUID id = jdbc.queryForObject("SELECT id FROM pay_fee_notes WHERE tenant_id = ? AND invoice_number = ?", UUID.class, t, first);
        TenantContext.setUserId(UUID.randomUUID().toString());
        bureau.cancelFeeNote(TenantId.of(t), id, "Billed the wrong month");
        assertEquals("ZETA-PFN-00002", feeNote(client, run));
        assertEquals("CANCELLED ZETA-PFN-00001", jdbc.queryForObject("SELECT status || ' ' || invoice_number FROM pay_fee_notes WHERE id = ?", String.class, id));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("UPDATE pay_fee_notes SET invoice_number = ? WHERE tenant_id = ? AND id <> ?", first, t, id));
    }

    @Test @DisplayName("The database itself refuses a second invoice with the same number")
    void theDatabaseRefusesARepeat() {
        String number = agencyInvoice(t, agencyClient(t));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("INSERT INTO reca_invoices (tenant_id, client_id, invoice_number, description, invoice_date, due_date, subtotal, vat_amount, total) "
                + "VALUES (?, ?, ?, 'Again', ?, ?, 100, 0, 100)", t, agencyClient(t), number, today, today));
    }

    @Test @DisplayName("Internal numbers that count the rows also give each of ten people their own")
    void internalNumbersAtOnce() throws Exception {
        UUID client = bureauClient(), employee = UUID.randomUUID();
        jdbc.update("INSERT INTO pay_employees (id, tenant_id, pay_client_id, employee_number, first_name, last_name, gross_salary) VALUES (?, ?, ?, 'E1', 'Ann', 'X', 1000)", employee, t, client);
        atOnce(10, i -> corrections.raise(TenantId.of(t), client, UUID.randomUUID(), new RaiseRequest(employee, "ARREARS", hundred, 1, "Hours left out in May", false)).toString());
        assertEquals("10 COR-0010", jdbc.queryForObject("SELECT count(DISTINCT correction_number) || ' ' || max(correction_number) FROM pay_corrections WHERE tenant_id = ?", String.class, t));

        atOnce(10, i -> investigations.open(TenantId.of(t), new AuditInvestigationService.Actor(UUID.randomUUID(), "Ann"), "Missing stock", "Stock left the store").toString());
        assertEquals(10, jdbc.queryForObject("SELECT count(DISTINCT number) FROM audit_investigations WHERE tenant_id = ?", Integer.class, t));

        UUID store = UUID.randomUUID(), shelf = UUID.randomUUID(), owner = UUID.randomUUID(), item = UUID.randomUUID();
        jdbc.update("INSERT INTO whse_warehouses (id, tenant_id, code, name) VALUES (?, ?, 'W', 'Main')", store, t);
        jdbc.update("INSERT INTO whse_clients (id, tenant_id, trading_name, created_at, updated_at) VALUES (?, ?, 'Owner', now(), now())", owner, t);
        jdbc.update("INSERT INTO whse_locations (id, tenant_id, code, warehouse_id, created_at, updated_at) VALUES (?, ?, 'A1', ?, now(), now())", shelf, t, store);
        jdbc.update("INSERT INTO whse_items (id, tenant_id, client_id, sku, description, created_at, updated_at) VALUES (?, ?, ?, 'S1', 'Boxes', now(), now())", item, t, owner);
        jdbc.update("INSERT INTO whse_inventory (id, tenant_id, client_id, item_id, location_id, qty_on_hand, created_at, updated_at) VALUES (gen_random_uuid(), ?, ?, ?, ?, 5, now(), now())", t, owner, item, shelf);
        atOnce(10, i -> counts.create(TenantId.of(t), null, null, false, null, UUID.randomUUID()).toString());
        assertEquals("10 CC-00010", jdbc.queryForObject("SELECT count(DISTINCT count_number) || ' ' || max(count_number) FROM whse_count_sessions WHERE tenant_id = ?", String.class, t));
    }

    // ── helpers ──────────────────────────────────────────────────────────────────

    private interface Job { String run(int i) throws Exception; }

    private static List<String> numbers(String format, int n) { return IntStream.rangeClosed(1, n).mapToObj(format::formatted).toList(); }

    /** What each gives, sorted. One that fails, fails the test. */
    private static List<String> atOnce(int n, Job job) throws Exception {
        CyclicBarrier gate = new CyclicBarrier(n);
        var pool = Executors.newFixedThreadPool(n);
        try {
            List<Future<String>> running = new ArrayList<>();
            for (int i = 0; i < n; i++) { int k = i; running.add(pool.submit((Callable<String>) () -> { gate.await(); return job.run(k); })); }
            List<String> made = new ArrayList<>();
            for (Future<String> f : running) made.add(f.get());
            return made.stream().sorted().toList();
        } finally { pool.shutdownNow(); }
    }
}
