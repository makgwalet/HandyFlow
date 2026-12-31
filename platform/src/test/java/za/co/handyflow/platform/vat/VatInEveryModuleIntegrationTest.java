package za.co.handyflow.platform.vat;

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
import za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyService;
import za.co.handyflow.platform.bookingagency.dto.CreateCreditNoteRequest;
import za.co.handyflow.platform.bookingagency.dto.GenerateRetainerInvoiceRequest;
import za.co.handyflow.platform.bookkeeping.application.internal.BkBillingService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyTrustTransactionService;
import za.co.handyflow.platform.facilitiesmanagement.application.internal.FmBillingService;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokCommissionInvoiceService;
import za.co.handyflow.platform.insurancebrokerage.domain.repository.InsBrokPolicyRepository;
import za.co.handyflow.platform.invoicing.application.internal.CompanyVatService;
import za.co.handyflow.platform.legalpractice.application.internal.LpBillingService;
import za.co.handyflow.platform.legalpractice.dto.GenerateInvoiceRequest;
import za.co.handyflow.platform.legalpractice.dto.RecordInvoicePaymentRequest;
import za.co.handyflow.platform.payrollbureau.application.internal.PayrollBureauService;
import za.co.handyflow.platform.payrollbureau.dto.CreatePayFeeNoteRequest;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyCreditNoteService;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyService;
import za.co.handyflow.platform.recruitmentagency.dto.CreateAgencyInvoiceRequest;
import za.co.handyflow.platform.recruitmentagency.dto.IssueCreditNoteRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.InvoiceVat.Lower;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.trainingprovider.application.internal.TrainProvBillingService;
import za.co.handyflow.platform.warehousing.application.internal.WhseBillingService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The same questions to every module that bills, against a real database: 3 x R33,33 for a company that is registered, not registered, or registered from a day on. A new biller
 * goes on the list {@link Biller}. The tax adviser's open questions are answered here with STANDARD only so that those modules can be asked too.
 * Needs Docker; skipped, not failed, without it.
 */
@SpringBootTest(properties = "handyflow.vat.treatments=WAREHOUSE_STORAGE=STANDARD,COLLECTIONS_COMMISSION=STANDARD,TRAINING=STANDARD,INSURANCE_COMMISSION=STANDARD")
@Testcontainers(disabledWithoutDocker = true)
class VatInEveryModuleIntegrationTest {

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

    private enum Biller {
        BOOKKEEPING("bk_invoices", "0.00"), TRAINING("trainprov_invoices", "0.00"), WAREHOUSING("whse_billing_invoices", "0.00"), COLLECTIONS("collagency_commission_invoices", "0.00"),
        PLACEMENT("reca_invoices", "15.00"), TEMP_STAFF("reca_invoices", "15.00"), BOOKING_AGENCY("booka_invoices", "15.00"), PAYROLL("pay_fee_notes", "15.00"),
        LEGAL("lp_invoices", "15.00"), INSURANCE("insbrok_commission_invoices", "0.00"), FACILITIES("fm_invoices", "0.00");
        final String table;
        /** The VAT it charged before, with the tick set where there was one. */
        final String before;
        Biller(String table, String before) { this.table = table; this.before = before; }
    }
    /** Made by a remittance and by a policy: nobody fills in a form where a line could be lowered. */
    private static final Set<Biller> NO_FORM = Set.of(Biller.COLLECTIONS, Biller.INSURANCE);

    @Autowired JdbcTemplate jdbc;
    @Autowired AccountingFacade accounting;
    @Autowired CompanyVatService companyVat;
    @Autowired BkBillingService bookkeeping;
    @Autowired TrainProvBillingService training;
    @Autowired WhseBillingService warehousing;
    @Autowired CollAgencyTrustTransactionService collections;
    @Autowired RecruitmentAgencyService recruitment;
    @Autowired RecruitmentAgencyCreditNoteService recruitmentCredits;
    @Autowired BookingAgencyService bookingAgency;
    @Autowired PayrollBureauService payroll;
    @Autowired LpBillingService legal;
    @Autowired InsBrokCommissionInvoiceService insurance;
    @Autowired InsBrokPolicyRepository policies;
    @Autowired FmBillingService facilities;

    final LocalDate today = LocalDate.now();
    final UUID me = UUID.randomUUID();
    UUID t;
    TenantId tenant;

    @BeforeEach void signIn() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("x", null, List.of(new SimpleGrantedAuthority("FACILITIESMANAGEMENT_ADMIN"))));
        TenantContext.setUserId(me.toString());
        TenantContext.setUserName("Ann");
    }

    @AfterEach void signOut() { SecurityContextHolder.clearContext(); TenantContext.clear(); }

    private void company() {
        t = UUID.randomUUID();
        tenant = TenantId.of(t);
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status, document_code, vat_number) VALUES (?, ?, 'Zeta', ?, ?, 'ACTIVE', 'ZETA', '4123456789')", t, t, "v" + t, t + "@example.com");
        accounting.getAccounts(tenant);   // the standard chart
    }

    /** The status from a day on. Written directly, because a person cannot save one in the past. */
    private void status(boolean registered, String rate, LocalDate from) {
        jdbc.update("INSERT INTO invoicing_vat_settings (id, tenant_id, vat_registered, standard_rate, effective_from) VALUES (gen_random_uuid(), ?, ?, ?, ?)", t, registered, new BigDecimal(rate), from);
    }
    private void registered() { status(true, "15.00", today.minusDays(60)); switchOn(); }
    private void switchOn() { companyVat.change(tenant, true, me); }

    /** Bills 3 x R33,33 in this module and returns the invoice's id. */
    private UUID bill(Biller b, List<Lower> lower) {
        UUID c = UUID.randomUUID();
        BigDecimal net = new BigDecimal("99.99"), third = new BigDecimal("33.33");
        LocalDate from = today.minusDays(20), due = today.plusDays(30);
        switch (b) {
            case BOOKKEEPING -> {
                jdbc.update("INSERT INTO bk_clients (id, tenant_id, client_code, trading_name) VALUES (?, ?, ?, 'C')", c, t, code(c));
                jdbc.update("INSERT INTO bk_service_agreements (id, tenant_id, client_id, billing_type, start_date, monthly_fee) VALUES (gen_random_uuid(), ?, ?, 'RETAINER', ?, ?)", t, c, from, net);
                return bookkeeping.generateInvoice(tenant, c, from, today, lower).id();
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
                return training.generateInvoice(tenant, c, today, lower).getId();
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
                UUID id = warehousing.generateInvoice(tenant, c, today, UUID.randomUUID(), lower).getId();
                warehousing.approveInvoice(tenant, id, "Fine", me);
                return id;
            }
            case COLLECTIONS -> {
                jdbc.update("INSERT INTO collagency_clients (id, tenant_id, trading_name, trust_balance, commission_rate_pct, created_at, updated_at) VALUES (?, ?, 'C', 999.90, 10, now(), now())", c, t);
                return collections.processRemittance(tenant, c, today, null, null).invoice().getId();
            }
            case PLACEMENT -> {
                UUID role = UUID.randomUUID(), person = UUID.randomUUID(), placement = UUID.randomUUID();
                jdbc.update("INSERT INTO reca_agency_clients (id, tenant_id, trading_name) VALUES (?, ?, 'C')", c, t);
                jdbc.update("INSERT INTO reca_requisitions (id, tenant_id, client_id, requisition_number, title) VALUES (?, ?, ?, ?, 'Driver')", role, t, c, code(role));
                jdbc.update("INSERT INTO reca_candidates (id, tenant_id, full_name) VALUES (?, ?, 'Ben')", person, t);
                jdbc.update("INSERT INTO reca_placements (id, tenant_id, requisition_id, candidate_id, client_id, stage, placement_fee_amount) VALUES (?, ?, ?, ?, ?, 'PLACED', ?)", placement, t, role, person, c, net);
                return recruitment.generateInvoice(tenant, placement, new CreateAgencyInvoiceRequest(today, due, true, lower)).id();
            }
            case TEMP_STAFF -> {
                jdbc.update("INSERT INTO reca_agency_clients (id, tenant_id, trading_name) VALUES (?, ?, 'C')", c, t);
                return recruitment.issueTempInvoice(tenant, c, "Hours", net, today, due, true, lower).id();
            }
            case BOOKING_AGENCY -> {
                jdbc.update("INSERT INTO booka_agency_clients (id, tenant_id, trading_name, monthly_retainer_amount) VALUES (?, ?, 'C', ?)", c, t, net);
                return bookingAgency.generateInvoice(tenant, c, new GenerateRetainerInvoiceRequest(from, today, today, due, true, null, lower)).id();
            }
            case PAYROLL -> {
                UUID run = UUID.randomUUID();
                jdbc.update("INSERT INTO pay_clients (id, tenant_id, trading_name, per_employee_fee) VALUES (?, ?, 'C', ?)", c, t, third);
                jdbc.update("INSERT INTO pay_runs (id, tenant_id, pay_client_id, pay_run_number, period_start, period_end, pay_date, tax_year, status, employee_count) VALUES (?, ?, ?, ?, ?, ?, ?, 2027, 'FINALISED', 3)", run, t, c, code(run), from, today, today);
                return payroll.generateFeeNote(tenant, c, new CreatePayFeeNoteRequest(run, today, due, true, lower)).id();
            }
            case LEGAL -> {
                jdbc.update("INSERT INTO lp_clients (id, tenant_id, name, client_type, status, created_at, updated_at) VALUES (?, ?, 'C', 'INDIVIDUAL', 'ACTIVE', now(), now())", c, t);
                var i = legal.generateInvoice(tenant, new GenerateInvoiceRequest(c, null, null, null, net, due, "Advice", null, lower));
                legal.markSent(tenant, i.id());
                // Posted when it is paid: in two parts, to see that the cents come out.
                legal.recordPayment(tenant, i.id(), new RecordInvoicePaymentRequest(new BigDecimal("33.34"), null, today, "EFT", null, "a" + i.id()), me, "Me");
                legal.recordPayment(tenant, i.id(), new RecordInvoicePaymentRequest(i.totalAmount().subtract(new BigDecimal("33.34")), null, today, "EFT", null, "b" + i.id()), me, "Me");
                return i.id();
            }
            case INSURANCE -> {
                UUID insurer = UUID.randomUUID(), policy = UUID.randomUUID();
                jdbc.update("INSERT INTO insbrok_clients (id, tenant_id, client_name, client_type, created_at, updated_at) VALUES (?, ?, 'C', 'COMPANY', now(), now())", c, t);
                jdbc.update("INSERT INTO insbrok_insurers (id, tenant_id, name, created_at, updated_at) VALUES (?, ?, 'I', now(), now())", insurer, t);
                jdbc.update("INSERT INTO insbrok_policies (id, tenant_id, client_id, insurer_id, line_of_business, status, premium_amount, commission_rate_pct, created_at, updated_at) VALUES (?, ?, ?, ?, 'MOTOR', 'ACTIVE', 999.90, 10, now(), now())", policy, t, c, insurer);
                return insurance.issueForPolicy(tenant, policies.findByTenantAndId(t, policy).orElseThrow()).getId();
            }
            case FACILITIES -> {
                jdbc.update("INSERT INTO fm_profiles (id, tenant_id, company_name, address) VALUES (gen_random_uuid(), ?, 'Zeta', '1 Long Street') ON CONFLICT DO NOTHING", t);
                jdbc.update("INSERT INTO fm_clients (id, tenant_id, client_code, trading_name) VALUES (?, ?, ?, 'C')", c, t, code(c));
                jdbc.update("INSERT INTO fm_service_agreements (id, tenant_id, client_id, billing_type, start_date, monthly_fee) VALUES (gen_random_uuid(), ?, ?, 'RETAINER', ?, ?)", t, c, from, net);
                UUID id = facilities.generateInvoice(tenant, c, from, today, null, null, lower).id();
                facilities.approveInvoice(tenant, id);
                return id;
            }
        }
        throw new IllegalStateException();
    }

    private static String code(UUID id) { return id.toString().substring(0, 8).toUpperCase(); }

    /** "net vat total type" of the invoice as stored. */
    private String stored(Biller b, UUID id) {
        String total = b == Biller.LEGAL ? "total_amount" : "total";
        return jdbc.queryForObject("SELECT subtotal || ' ' || vat_amount || ' ' || " + total + " || ' ' || COALESCE(vat_type, 'none') FROM " + b.table + " WHERE id = ? AND tenant_id = ?", String.class, id, t);
    }

    /** "debtors revenue vat": what the company's invoices came to in the ledger. */
    private String ledger() {
        List<String> out = new ArrayList<>();
        for (String[] a : new String[][]{{"1100", "1"}, {"4000", "-1"}, {"2100", "-1"}})
            out.add(jdbc.queryForObject("SELECT COALESCE(sum(COALESCE(l.debit_amount, 0) - COALESCE(l.credit_amount, 0)), 0) * " + a[1] + " FROM acc_journal_lines l JOIN acc_accounts a ON a.id = l.account_id "
                    + "JOIN acc_journal_entries e ON e.id = l.journal_entry_id WHERE a.tenant_id = ? AND a.account_code = ? AND e.deleted_at IS NULL AND e.status <> 'DRAFT'", BigDecimal.class, t, a[0]).setScale(2).toPlainString());
        return String.join(" ", out);
    }

    // ── the questions ────────────────────────────────────────────────────────────

    @Test @DisplayName("Registered: net, 15% and total on the invoice, and revenue without the VAT in the ledger")
    void registeredCompany() {
        for (Biller b : Biller.values()) {
            company();
            registered();
            assertEquals("99.99 15.00 114.99 STANDARD", stored(b, bill(b, null)), b.name());
            assertEquals("114.99 99.99 15.00", ledger(), b.name());
            if (b == Biller.FACILITIES) assertEquals("4123456789", jdbc.queryForObject("SELECT supplier_vat_number FROM fm_invoices WHERE tenant_id = ?", String.class, t), "the number from the company's details");
        }
    }

    @Test @DisplayName("Not registered: no VAT, whatever was ticked or set in the module")
    void notRegisteredCompany() {
        for (Biller b : Biller.values()) {
            company();
            status(false, "0.00", today.minusDays(60));
            switchOn();
            if (b == Biller.INSURANCE) jdbc.update("INSERT INTO insbrok_settings (tenant_id, vat_rate_pct) VALUES (?, 15)", t);
            if (b == Biller.FACILITIES) jdbc.update("INSERT INTO fm_profiles (id, tenant_id, company_name, address, vat_registered, vat_number, vat_rate) VALUES (gen_random_uuid(), ?, 'Zeta', '1 Long Street', TRUE, '4123456789', 15)", t);
            assertEquals("99.99 0.00 99.99 NOT_REGISTERED", stored(b, bill(b, null)), b.name());
            assertEquals("99.99 99.99 0.00", ledger(), b.name());
        }
    }

    @Test @DisplayName("Registered from a day on: the day before has no VAT, the day itself has")
    void registeredFromADay() {
        for (Biller b : Biller.values()) {
            company();
            status(false, "0.00", today.minusDays(60));
            status(true, "15.00", today.plusDays(1));
            switchOn();
            assertEquals("99.99 0.00 99.99 NOT_REGISTERED", stored(b, bill(b, null)), b.name());
            company();
            status(false, "0.00", today.minusDays(60));
            status(true, "15.00", today);
            switchOn();
            assertEquals("99.99 15.00 114.99 STANDARD", stored(b, bill(b, null)), b.name());
        }
    }

    @Test @DisplayName("Zero-rated and exempt: no VAT, with the reason on the invoice; without a reason it is refused")
    void loweredLines() {
        for (Biller b : Biller.values()) {
            if (NO_FORM.contains(b)) continue;
            company();
            registered();
            for (String type : List.of("ZERO_RATED", "EXEMPT")) {
                UUID id = bill(b, List.of(new Lower(null, type, "Client in Namibia")));
                assertEquals("99.99 0.00 99.99 " + type, stored(b, id), b.name());
                assertEquals("Client in Namibia", jdbc.queryForObject("SELECT vat_reason FROM " + b.table + " WHERE id = ?", String.class, id), b.name());
            }
            assertEquals("VAT_LOWER_REASON", assertThrows(HandyFlowException.class, () -> bill(b, List.of(new Lower(null, "EXEMPT", null))), b.name()).getErrorCode());
        }
    }

    @Test @DisplayName("A company that is not switched over is billed as before, and so is one that goes back")
    void offByDefault() {
        for (Biller b : Biller.values()) {
            company();
            status(true, "15.00", today.minusDays(60));
            String old = "99.99 " + b.before + " " + new BigDecimal("99.99").add(new BigDecimal(b.before)) + " none";
            assertEquals(old, stored(b, bill(b, null)), b.name());
            switchOn();
            UUID changed = bill(b, null);
            companyVat.change(tenant, false, me);
            assertEquals("99.99 15.00 114.99 STANDARD", stored(b, changed), b.name() + ": an invoice stays as it was made");
        }
    }

    @Test @DisplayName("A credit note takes back VAT at the rate of the invoice, also after the company left the register")
    void creditNoteAtTheOldRate() {
        for (Biller b : List.of(Biller.TEMP_STAFF, Biller.BOOKING_AGENCY, Biller.INSURANCE)) {
            company();
            registered();
            UUID id = bill(b, null);
            jdbc.update("UPDATE invoicing_vat_settings SET vat_registered = FALSE, standard_rate = 0 WHERE tenant_id = ?", t);
            BigDecimal all = new BigDecimal("114.99");
            String notes = b == Biller.TEMP_STAFF ? "reca_credit_notes" : b == Biller.BOOKING_AGENCY ? "booka_credit_notes" : "insbrok_commission_credit_notes";
            if (b == Biller.TEMP_STAFF) recruitmentCredits.issue(tenant, id, new IssueCreditNoteRequest(all, "Hours never worked"), me, "Ann");
            else if (b == Biller.BOOKING_AGENCY) { bookingAgency.sendInvoice(tenant, id); bookingAgency.createCreditNote(tenant, id, new CreateCreditNoteRequest(all, "Service not given"), me, "Ann"); }
            else insurance.issueCreditNote(tenant, id, all, "Policy cancelled", me);
            assertEquals("99.99 15.00 114.99", jdbc.queryForObject("SELECT subtotal || ' ' || vat_amount || ' ' || total FROM " + notes + " WHERE invoice_id = ?", String.class, id), b.name());
            assertEquals("0.00 0.00 0.00", ledger(), b.name());
        }
    }

    @Test @DisplayName("A voided bookkeeping invoice takes revenue and VAT back out of the ledger")
    void voidTakesTheVatBack() {
        company();
        registered();
        UUID id = bill(Biller.BOOKKEEPING, null);
        bookkeeping.voidInvoice(tenant, id, me, "Wrong month billed");
        assertEquals("0.00 0.00 0.00", ledger());
    }

    @Test @DisplayName("The switch needs a VAT status that somebody saved, an invoice date before it is refused, and the database refuses VAT for a company that is not registered")
    void theSwitch() {
        company();
        assertEquals("VAT_STATUS_NOT_SET", assertThrows(HandyFlowException.class, this::switchOn).getErrorCode());
        status(true, "15.00", today.plusDays(5));
        assertEquals("VAT_STATUS_NOT_SET", assertThrows(HandyFlowException.class, this::switchOn).getErrorCode(), "one that has not started is not enough");
        status(false, "0.00", today);
        switchOn();
        assertEquals("VAT_NOT_KNOWN", assertThrows(HandyFlowException.class, () -> companyVat.at(tenant, today.minusDays(1))).getErrorCode());
        UUID id = bill(Biller.BOOKKEEPING, null);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("UPDATE bk_invoices SET vat_amount = 15 WHERE id = ?", id));
    }
}
