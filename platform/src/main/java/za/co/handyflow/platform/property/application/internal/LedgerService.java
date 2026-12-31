package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.property.domain.model.PropertyGlRules;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest.JournalLineRequest;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.property.domain.model.RentEngine.Open;
import za.co.handyflow.platform.property.dto.LedgerDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;
import za.co.handyflow.platform.shared.InvoiceVat;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The lease ledger: charges, receipts, credits and reversals, with allocation, VAT and general-ledger posting (rules R-BIL, R-ALC,
 * R-GL, R-VAT in PROPERTY-04). All money events on a lease go through here. The monthly rent view the screens and the portal read
 * ({@code lease_payments}) is kept in step with the ledger by {@link #syncLegacy}.
 *
 * <p>Plain JDBC on purpose: every statement is tenant-scoped in its own WHERE clause, and a receipt locks the lease row first, so two
 * receipts on one lease cannot interleave (R-ALC-06).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LedgerService {

    private final JdbcTemplate jdbc;
    private final AccountingFacade accountingFacade;
    private final InvoiceVat companyVat;
    private final TenantSequenceService sequences;
    private final PropertyScopeService scope;
    private final org.springframework.transaction.PlatformTransactionManager txManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    // ── Settings ────────────────────────────────────────────────────────────

    /**
     * Read the settings. The first time a tenant asks, the row is created with the defaults. Many callers are read-only
     * transactions, which cannot insert, so the row is only created when it is missing and the insert is tried in its own transaction.
     */
    public SettingsResponse settings(TenantId tenantId) {
        Integer have = jdbc.queryForObject("SELECT count(*) FROM property_settings WHERE tenant_id = ?", Integer.class, tenantId.getValue());
        if (have == null || have == 0) createSettings(tenantId);
        return jdbc.queryForObject("""
                SELECT grace_days, ar_account_code, rent_account_code, other_income_code, vat_account_code,
                       deposit_account_code, deposit_interest_code, auto_billing FROM property_settings WHERE tenant_id = ?
                """, (rs, i) -> new SettingsResponse(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getString(7), rs.getBoolean(8)), tenantId.getValue());
    }

    private void createSettings(TenantId tenantId) {
        try {
            new org.springframework.transaction.support.TransactionTemplate(txManager, new org.springframework.transaction.support.DefaultTransactionDefinition(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW))
                    .executeWithoutResult(st -> jdbc.update("INSERT INTO property_settings (tenant_id) VALUES (?) ON CONFLICT DO NOTHING", tenantId.getValue()));
        } catch (RuntimeException e) {
            // another request made the row first, or the database refused; the defaults below are read again either way
        }
    }

    @Transactional
    public SettingsResponse saveSettings(TenantId tenantId, SettingsRequest r) {
        SettingsResponse cur = settings(tenantId);
        jdbc.update("""
                UPDATE property_settings SET grace_days = ?, ar_account_code = ?, rent_account_code = ?, other_income_code = ?,
                       vat_account_code = ?, deposit_account_code = ?, deposit_interest_code = ?, auto_billing = ?, updated_at = now()
                 WHERE tenant_id = ?
                """, r.graceDays(), pick(r.arAccountCode(), cur.arAccountCode()), pick(r.rentAccountCode(), cur.rentAccountCode()),
                pick(r.otherIncomeCode(), cur.otherIncomeCode()), pick(r.vatAccountCode(), cur.vatAccountCode()),
                pick(r.depositAccountCode(), cur.depositAccountCode()), pick(r.depositInterestCode(), cur.depositInterestCode()),
                r.autoBilling() != null ? r.autoBilling() : cur.autoBilling(), tenantId.getValue());
        return settings(tenantId);
    }

    private static String pick(String given, String current) { return given == null || given.isBlank() ? current : given.trim(); }

    // ── Lease facts ─────────────────────────────────────────────────────────

    public record LeaseRow(UUID id, UUID tenantId, UUID unitId, String lessee, String email, LocalDate start, LocalDate end, String status,
                           BigDecimal rent, int paymentDay, BigDecimal escalationRate, String vat, String unitLabel) {}

    public LeaseRow lease(TenantId tenantId, UUID leaseId) {
        List<LeaseRow> rows = jdbc.query(LEASE_SQL + " AND l.id = ?", LEASE_MAPPER, tenantId.getValue(), leaseId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Lease", String.valueOf(leaseId));
        return rows.get(0);
    }

    /** Leases that bill in the month: not deleted, and running on at least one day of it. */
    public List<LeaseRow> billableLeases(TenantId tenantId, int year, int month) {
        List<LeaseRow> all = jdbc.query(LEASE_SQL + " AND l.status IN ('ACTIVE','TERMINATED','EXPIRED') ORDER BY u.unit_number, l.start_date",
                LEASE_MAPPER, tenantId.getValue());
        List<LeaseRow> out = new ArrayList<>();
        for (LeaseRow l : all) if (RentEngine.coversMonth(l.start(), l.end(), year, month)) out.add(l);
        return out;
    }

    private static final String LEASE_SQL = """
            SELECT l.id, l.tenant_id, l.unit_id, l.lessee_name, l.lessee_email, l.start_date, l.end_date, l.status, l.monthly_rent,
                   l.payment_day, l.escalation_rate, l.vat_treatment, (p.name || ' / ' || u.unit_number) AS unit_label
              FROM leases l JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
             WHERE l.tenant_id = ? AND l.deleted_at IS NULL
            """;

    private static final org.springframework.jdbc.core.RowMapper<LeaseRow> LEASE_MAPPER = (rs, i) -> new LeaseRow(
            rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5),
            rs.getDate(6).toLocalDate(), rs.getDate(7) == null ? null : rs.getDate(7).toLocalDate(), rs.getString(8), rs.getBigDecimal(9),
            rs.getInt(10), rs.getBigDecimal(11), rs.getString(12), rs.getString(13));

    // ── Rent terms and escalation ───────────────────────────────────────────

    public List<RentEngine.Term> terms(UUID leaseId) {
        return jdbc.query("SELECT effective_from, monthly_rent FROM lease_terms WHERE lease_id = ? ORDER BY effective_from",
                (rs, i) -> new RentEngine.Term(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2)), leaseId);
    }

    public List<TermResponse> termHistory(TenantId tenantId, UUID leaseId) {
        lease(tenantId, leaseId);
        return jdbc.query("SELECT effective_from, monthly_rent, reason FROM lease_terms WHERE lease_id = ? AND tenant_id = ? ORDER BY effective_from",
                (rs, i) -> new TermResponse(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2), rs.getString(3)), leaseId, tenantId.getValue());
    }

    /** Records the rent from a date on (never changes charges already posted). */
    @Transactional
    public void recordTerm(TenantId tenantId, UUID leaseId, LocalDate effectiveFrom, BigDecimal rent, String reason) {
        jdbc.update("""
                INSERT INTO lease_terms (tenant_id, lease_id, effective_from, monthly_rent, reason) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (lease_id, effective_from) DO UPDATE SET monthly_rent = EXCLUDED.monthly_rent, reason = EXCLUDED.reason
                """, tenantId.getValue(), leaseId, Date.valueOf(effectiveFrom), RentEngine.money(rent), reason);
    }

    /**
     * A manual rent change takes effect this month when this month's rent has not been charged yet, otherwise next month, so a
     * posted charge is never changed behind its back (R-ESC-05). Returns the date it takes effect.
     */
    @Transactional
    public LocalDate recordRentChange(TenantId tenantId, UUID leaseId, BigDecimal rent, LocalDate today, String reason) {
        LocalDate first = today.withDayOfMonth(1);
        Integer charged = jdbc.queryForObject("""
                SELECT count(*) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND charge_type = 'RENT' AND reversed = FALSE
                   AND period_year = ? AND period_month = ?
                """, Integer.class, leaseId, first.getYear(), first.getMonthValue());
        LocalDate effective = charged != null && charged > 0 ? first.plusMonths(1) : first;
        recordTerm(tenantId, leaseId, effective, rent, reason);
        return effective;
    }

    /** Escalations due for this lease under its own plan: fixed (the lease rate), stepped, or CPI. */
    public List<RentEngine.Escalation> escalationsFor(LeaseRow lease, List<RentEngine.Term> terms, LocalDate asOf) {
        List<Map<String, Object>> k = jdbc.queryForList("SELECT escalation_kind, cpi_margin, cpi_cap FROM leases WHERE id = ?", lease.id());
        String kind = k.isEmpty() ? "FIXED" : String.valueOf(k.get(0).get("escalation_kind"));
        RentEngine.RateSource source;
        if ("STEPPED".equals(kind)) {
            Map<Integer, BigDecimal> steps = new java.util.HashMap<>();
            jdbc.query("SELECT anniversary_no, percent FROM lease_escalation_steps WHERE lease_id = ?", rs -> { steps.put(rs.getInt(1), rs.getBigDecimal(2)); }, lease.id());
            source = za.co.handyflow.platform.property.domain.model.EscalationRules.stepped(steps);
        } else if ("CPI".equals(kind)) {
            Map<Integer, BigDecimal> cpi = new java.util.HashMap<>();
            jdbc.query("SELECT effective_year, percent FROM property_cpi_rates WHERE tenant_id = ?", rs -> { cpi.put(rs.getInt(1), rs.getBigDecimal(2)); }, lease.tenantId());
            source = za.co.handyflow.platform.property.domain.model.EscalationRules.cpi(cpi, (BigDecimal) k.get(0).get("cpi_margin"), (BigDecimal) k.get(0).get("cpi_cap"));
        } else {
            source = za.co.handyflow.platform.property.domain.model.EscalationRules.fixed(lease.escalationRate());
        }
        return RentEngine.escalationsDue(lease.start(), source, terms, asOf);
    }

    /** Applies the anniversary escalations that are due and not yet applied (one per anniversary) and updates the lease's current rent. */
    @Transactional
    public List<RentEngine.Escalation> applyEscalations(LeaseRow lease, LocalDate asOf) {
        List<RentEngine.Term> terms = terms(lease.id());
        if (terms.isEmpty()) {
            recordTerm(TenantId.of(lease.tenantId()), lease.id(), lease.start(), lease.rent(), "OPENING");
            terms = terms(lease.id());
        }
        List<RentEngine.Escalation> due = escalationsFor(lease, terms, asOf);
        for (RentEngine.Escalation e : due) recordTerm(TenantId.of(lease.tenantId()), lease.id(), e.effectiveFrom(), e.newRent(), "ESCALATION");
        if (!due.isEmpty()) {
            BigDecimal latest = due.get(due.size() - 1).newRent();
            jdbc.update("UPDATE leases SET monthly_rent = ?, version = version + 1, updated_at = now() WHERE id = ? AND tenant_id = ?",
                    latest, lease.id(), lease.tenantId());
        }
        return due;
    }

    // ── Recurring charges ───────────────────────────────────────────────────

    public List<RecurringChargeResponse> recurring(TenantId tenantId, UUID leaseId) {
        lease(tenantId, leaseId);
        return jdbc.query("""
                SELECT id, lease_id, charge_type, description, amount, vat_treatment, start_date, end_date, active
                  FROM lease_recurring_charges WHERE lease_id = ? AND tenant_id = ? ORDER BY created_at
                """, (rs, i) -> new RecurringChargeResponse(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                rs.getBigDecimal(5), rs.getString(6), rs.getDate(7).toLocalDate(), rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate(),
                rs.getBoolean(9)), leaseId, tenantId.getValue());
    }

    @Transactional
    public RecurringChargeResponse addRecurring(TenantId tenantId, UUID leaseId, RecurringChargeRequest r) {
        lease(tenantId, leaseId);
        String type = chargeType(r.chargeType());
        if (!Set.of("PARKING", "UTILITIES", "LEVY", "OPEX", "OTHER").contains(type))
            throw bad("A recurring charge is parking, utilities, levy or other. Rent comes from the lease.", "CHARGE_TYPE");
        if (r.endDate() != null && r.endDate().isBefore(r.startDate())) throw bad("The end date is before the start date.", "DATES");
        String vat = vatOrNull(r.vatTreatment());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lease_recurring_charges (id, tenant_id, lease_id, charge_type, description, amount, vat_treatment, start_date, end_date)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, tenantId.getValue(), leaseId, type, r.description().trim(), RentEngine.money(r.amount()), vat,
                Date.valueOf(r.startDate()), r.endDate() == null ? null : Date.valueOf(r.endDate()));
        return recurring(tenantId, leaseId).stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public void stopRecurring(TenantId tenantId, UUID leaseId, UUID id) {
        int n = jdbc.update("UPDATE lease_recurring_charges SET active = FALSE, end_date = COALESCE(end_date, ?) WHERE id = ? AND lease_id = ? AND tenant_id = ?",
                Date.valueOf(LocalDate.now()), id, leaseId, tenantId.getValue());
        if (n == 0) throw new ResourceNotFoundException("Recurring charge", id.toString());
    }

    // ── Charges ─────────────────────────────────────────────────────────────

    /**
     * Posts one charge. Returns the new transaction id, or null when the same charge already exists for the month (a repeated run).
     * {@code excl} is the amount before VAT; VAT is added when the lease (or the charge) is standard-rated.
     */
    @Transactional
    public UUID postCharge(TenantId tenantId, LeaseRow lease, String chargeType, String description, Integer year, Integer month,
                           LocalDate dueDate, BigDecimal excl, String vatOverride, UUID runId, UUID userId, String notes) {
        String type = chargeType(chargeType);
        BigDecimal net = RentEngine.money(excl);
        if (net.signum() <= 0) throw bad("A charge must be more than zero.", "AMOUNT");
        boolean standard = !"DEPOSIT".equals(type) && "STANDARD".equals(vatOverride != null ? vatOverride : lease.vat());   // a deposit is not a supply
        BigDecimal vat = RentEngine.vat(net, companyVat.tickedRate(tenantId, LocalDate.now(), standard), standard);
        BigDecimal gross = net.add(vat);
        UUID id = UUID.randomUUID();
        String ref = "RENT".equals(type) && year != null ? "RENT-" + year + String.format("%02d", month) : type;
        int n = jdbc.update("""
                INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, charge_type, period_year, period_month, tx_date, due_date,
                                                amount_excl, vat_amount, amount, description, reference, billing_run_id, created_by)
                VALUES (?, ?, ?, 'CHARGE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """, id, tenantId.getValue(), lease.id(), type, year, month, Date.valueOf(dueDate), Date.valueOf(dueDate), net, vat, gross,
                description, ref, runId, userId);
        if (n == 0) return null;

        if (vat.signum() > 0) {
            String invoice = "TI-" + dueDate.getYear() + "-" + String.format("%05d", sequences.nextValue(tenantId, "property-tax-invoice"));
            jdbc.update("UPDATE lease_transactions SET invoice_number = ? WHERE id = ?", invoice, id);
        }
        postJournal(tenantId, "CHARGE", id, type, dueDate, description, lease, net, vat, gross, null, false);
        autoAllocateCredit(tenantId, lease.id());
        syncLegacy(tenantId, lease.id(), List.of(id), notes);
        return id;
    }

    // ── Receipts ────────────────────────────────────────────────────────────

    /**
     * Records money received. It pays the named charge first (the screen's "pay this month"), then the oldest debt; anything left
     * stays as credit on the lease and is matched to the next charges automatically.
     */
    @Transactional
    public ReceiptResult receive(TenantId tenantId, UUID leaseId, BigDecimal amount, LocalDate paidDate, String method, String reference,
                                 UUID bankAccountId, UUID firstChargeId, UUID userId) {
        LeaseRow lease = lease(tenantId, leaseId);
        lockLease(tenantId, leaseId);
        BigDecimal paid = RentEngine.money(amount);
        if (paid.signum() <= 0) throw bad("The amount must be more than zero.", "AMOUNT");
        if (paidDate == null) throw bad("A paid date is needed.", "DATE");
        if (paidDate.isAfter(LocalDate.now())) throw bad("The paid date cannot be in the future.", "DATE");
        UUID bank = resolveBank(tenantId, bankAccountId);

        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, tx_date, amount_excl, vat_amount, amount, description,
                                                reference, method, bank_account_id, created_by)
                VALUES (?, ?, ?, 'RECEIPT', ?, ?, 0, ?, 'Payment received', ?, ?, ?, ?)
                """, id, tenantId.getValue(), leaseId, Date.valueOf(paidDate), paid, paid, reference, method, bank, userId);

        RentEngine.Allocation a = RentEngine.allocate(openCharges(tenantId, leaseId), paid, firstChargeId);
        List<UUID> touched = new ArrayList<>();
        BigDecimal allocated = BigDecimal.ZERO;
        for (RentEngine.Part p : a.parts()) {
            insertAllocation(tenantId, leaseId, id, p.chargeId(), p.amount());
            touched.add(p.chargeId());
            allocated = allocated.add(p.amount());
        }
        postJournal(tenantId, "RECEIPT", id, null, paidDate, "Rent received " + lease.lessee(), lease, paid, BigDecimal.ZERO, paid, bank, false);
        syncLegacy(tenantId, leaseId, touched, null);
        refreshDepositFlag(tenantId, leaseId);
        return new ReceiptResult(id, RentEngine.money(allocated), RentEngine.money(a.credit()), touched);
    }

    /** A write-off, waiver or discount against one charge (R-BIL-07: corrections are credits, never edits). */
    @Transactional
    public UUID credit(TenantId tenantId, UUID leaseId, UUID chargeId, BigDecimal amount, String reason, UUID userId) {
        LeaseRow lease = lease(tenantId, leaseId);
        lockLease(tenantId, leaseId);
        Open target = openCharges(tenantId, leaseId).stream().filter(o -> o.id().equals(chargeId)).findFirst()
                .orElseThrow(() -> bad("That charge is not open on this lease.", "CHARGE_NOT_OPEN"));
        BigDecimal cr = RentEngine.money(amount);
        if (cr.signum() <= 0) throw bad("The amount must be more than zero.", "AMOUNT");
        if (cr.compareTo(target.owing()) > 0) throw bad("That is more than is owed on the charge (" + target.owing().toPlainString() + ").", "AMOUNT");

        Map<String, Object> c = jdbc.queryForMap("SELECT charge_type, amount, amount_excl, vat_amount, period_year, period_month FROM lease_transactions WHERE id = ?", chargeId);
        BigDecimal gross = (BigDecimal) c.get("amount"), vatAll = (BigDecimal) c.get("vat_amount");
        BigDecimal vat = gross.signum() == 0 ? BigDecimal.ZERO : RentEngine.money(vatAll.multiply(cr).divide(gross, 2, java.math.RoundingMode.HALF_UP));
        BigDecimal excl = cr.subtract(vat);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, charge_type, period_year, period_month, tx_date,
                                                amount_excl, vat_amount, amount, description, reason, reverses_id, created_by)
                VALUES (?, ?, ?, 'CREDIT', ?, ?, ?, ?, ?, ?, ?, 'Credit note', ?, NULL, ?)
                """, id, tenantId.getValue(), leaseId, c.get("charge_type"), c.get("period_year"), c.get("period_month"),
                Date.valueOf(LocalDate.now()), excl, vat, cr, reason, userId);
        insertAllocation(tenantId, leaseId, id, chargeId, cr);
        if (vat.signum() > 0) {
            String no = "CN-" + LocalDate.now().getYear() + "-" + String.format("%05d", sequences.nextValue(tenantId, "property-credit-note"));
            jdbc.update("UPDATE lease_transactions SET invoice_number = ? WHERE id = ?", no, id);
        }
        postJournal(tenantId, "CREDIT", id, (String) c.get("charge_type"), LocalDate.now(), "Credit: " + reason, lease, excl, vat, cr, null, false);
        syncLegacy(tenantId, leaseId, List.of(chargeId), null);
        return id;
    }

    /**
     * Undoes a receipt or credit (bounced payment, wrong lease): the charges it paid re-open and the journal is reversed. An unpaid
     * charge can be reversed too (billed in error); a charge that has been paid or credited must have those undone first.
     */
    @Transactional
    public UUID reverse(TenantId tenantId, UUID leaseId, UUID txId, String reason, UUID userId) {
        LeaseRow lease = lease(tenantId, leaseId);
        lockLease(tenantId, leaseId);
        List<Map<String, Object>> found = jdbc.queryForList("""
                SELECT id, tx_type, charge_type, period_year, period_month, tx_date, amount_excl, vat_amount, amount, reversed, bank_account_id, description
                  FROM lease_transactions WHERE id = ? AND lease_id = ? AND tenant_id = ?
                """, txId, leaseId, tenantId.getValue());
        if (found.isEmpty()) throw new ResourceNotFoundException("Transaction", txId.toString());
        Map<String, Object> t = found.get(0);
        String type = (String) t.get("tx_type");
        if ("REVERSAL".equals(type)) throw bad("A reversal cannot be reversed.", "NOT_REVERSIBLE");
        if (Boolean.TRUE.equals(t.get("reversed"))) throw bad("This has already been reversed.", "ALREADY_REVERSED");

        List<UUID> touched = new ArrayList<>();
        if ("CHARGE".equals(type)) {
            Integer live = jdbc.queryForObject("SELECT count(*) FROM lease_allocations WHERE charge_id = ? AND reversed = FALSE", Integer.class, txId);
            if (live != null && live > 0) throw bad("This charge has been paid or credited. Reverse those first.", "CHARGE_ALLOCATED");
            touched.add(txId);
        } else {
            for (UUID c : jdbc.queryForList("SELECT charge_id FROM lease_allocations WHERE receipt_id = ? AND reversed = FALSE", UUID.class, txId)) touched.add(c);
            jdbc.update("UPDATE lease_allocations SET reversed = TRUE WHERE receipt_id = ? AND reversed = FALSE", txId);
        }
        jdbc.update("UPDATE lease_transactions SET reversed = TRUE, version = version + 1 WHERE id = ?", txId);

        UUID rev = UUID.randomUUID();
        BigDecimal excl = (BigDecimal) t.get("amount_excl"), vat = (BigDecimal) t.get("vat_amount"), gross = (BigDecimal) t.get("amount");
        jdbc.update("""
                INSERT INTO lease_transactions (id, tenant_id, lease_id, tx_type, charge_type, period_year, period_month, tx_date, amount_excl,
                                                vat_amount, amount, description, reason, reverses_id, bank_account_id, created_by)
                VALUES (?, ?, ?, 'REVERSAL', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, rev, tenantId.getValue(), leaseId, t.get("charge_type"), t.get("period_year"), t.get("period_month"), Date.valueOf(LocalDate.now()),
                excl, vat, gross, "Reversal of " + type.toLowerCase(), reason, txId, t.get("bank_account_id"), userId);
        UUID bank = t.get("bank_account_id") instanceof UUID u ? u : null;
        postJournal(tenantId, "REVERSAL", rev, (String) t.get("charge_type"), LocalDate.now(), "Reversal: " + reason, lease, excl, vat, gross, bank, true,
                type);
        syncLegacy(tenantId, leaseId, touched, null);
        autoAllocateCredit(tenantId, leaseId);
        refreshDepositFlag(tenantId, leaseId);
        return rev;
    }

    // ── Reading the ledger ──────────────────────────────────────────────────

    public List<Open> openCharges(TenantId tenantId, UUID leaseId) {
        return jdbc.query("""
                SELECT c.id, c.due_date, c.charge_type, c.amount - COALESCE(a.paid, 0) AS owing
                  FROM lease_transactions c
                  LEFT JOIN (SELECT charge_id, sum(amount) AS paid FROM lease_allocations WHERE reversed = FALSE AND lease_id = ? GROUP BY charge_id) a
                         ON a.charge_id = c.id
                 WHERE c.lease_id = ? AND c.tenant_id = ? AND c.tx_type = 'CHARGE' AND c.reversed = FALSE AND c.amount - COALESCE(a.paid, 0) > 0
                 ORDER BY c.due_date
                """, (rs, i) -> new Open(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getBigDecimal(4)),
                leaseId, leaseId, tenantId.getValue());
    }

    /** Receipts and credits with money not yet matched to a charge. */
    private List<Object[]> freeCredit(UUID leaseId) {
        return jdbc.query("""
                SELECT t.id, t.amount - COALESCE((SELECT sum(a.amount) FROM lease_allocations a WHERE a.receipt_id = t.id AND a.reversed = FALSE), 0) AS free
                  FROM lease_transactions t
                 WHERE t.lease_id = ? AND t.tx_type IN ('RECEIPT','CREDIT') AND t.reversed = FALSE
                 ORDER BY t.tx_date, t.created_at
                """, (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getBigDecimal(2)}, leaseId).stream()
                .filter(r -> ((BigDecimal) r[1]).signum() > 0).toList();
    }

    /** Matches money received earlier (credit) to charges that have just been raised (R-ALC-03). */
    private void autoAllocateCredit(TenantId tenantId, UUID leaseId) {
        List<Object[]> pools = freeCredit(leaseId);
        if (pools.isEmpty()) return;
        List<Open> open = new ArrayList<>(openCharges(tenantId, leaseId));
        Set<UUID> touched = new LinkedHashSet<>();
        for (Object[] pool : pools) {
            if (open.isEmpty()) break;
            RentEngine.Allocation a = RentEngine.allocate(open, (BigDecimal) pool[1], null);
            for (RentEngine.Part p : a.parts()) {
                insertAllocation(tenantId, leaseId, (UUID) pool[0], p.chargeId(), p.amount());
                touched.add(p.chargeId());
                open = new ArrayList<>(open.stream().map(o -> o.id().equals(p.chargeId())
                        ? new Open(o.id(), o.due(), o.chargeType(), o.owing().subtract(p.amount())) : o).filter(o -> o.owing().signum() > 0).toList());
            }
        }
        if (!touched.isEmpty()) syncLegacy(tenantId, leaseId, touched, null);
    }

    public LedgerResponse ledger(TenantId tenantId, UUID leaseId) {
        lease(tenantId, leaseId);
        SettingsResponse s = settings(tenantId);
        List<TxRow> rows = new ArrayList<>();
        BigDecimal running = BigDecimal.ZERO;
        List<Map<String, Object>> list = jdbc.queryForList("""
                SELECT t.id, t.tx_type, t.charge_type, t.tx_date, t.due_date, t.description, t.reference, t.method, t.amount_excl, t.vat_amount,
                       t.amount, t.reversed, t.reason, t.invoice_number, r.tx_type AS reverses_type,
                       COALESCE((SELECT sum(a.amount) FROM lease_allocations a WHERE a.reversed = FALSE AND (a.charge_id = t.id OR a.receipt_id = t.id)), 0) AS allocated
                  FROM lease_transactions t LEFT JOIN lease_transactions r ON r.id = t.reverses_id
                 WHERE t.lease_id = ? AND t.tenant_id = ?
                 ORDER BY t.tx_date, t.created_at
                """, leaseId, tenantId.getValue());
        for (Map<String, Object> m : list) {
            String type = (String) m.get("tx_type");
            BigDecimal amount = (BigDecimal) m.get("amount");
            boolean up = "CHARGE".equals(type) || ("REVERSAL".equals(type) && ("RECEIPT".equals(m.get("reverses_type")) || "CREDIT".equals(m.get("reverses_type"))));
            running = up ? running.add(amount) : running.subtract(amount);
            BigDecimal alloc = (BigDecimal) m.get("allocated");
            BigDecimal owing = "CHARGE".equals(type) && !Boolean.TRUE.equals(m.get("reversed")) ? amount.subtract(alloc) : null;
            rows.add(new TxRow((UUID) m.get("id"), type, (String) m.get("charge_type"), toDate(m.get("tx_date")), toDate(m.get("due_date")),
                    (String) m.get("description"), (String) m.get("reference"), (String) m.get("method"), (BigDecimal) m.get("amount_excl"),
                    (BigDecimal) m.get("vat_amount"), amount, alloc, owing, Boolean.TRUE.equals(m.get("reversed")), (String) m.get("reason"),
                    (String) m.get("invoice_number"), RentEngine.money(running)));
        }
        List<Open> open = openCharges(tenantId, leaseId);
        BigDecimal owing = open.stream().map(Open::owing).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = freeCredit(leaseId).stream().map(r -> (BigDecimal) r[1]).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal overdue = open.stream().filter(o -> RentEngine.overdue(o.due(), s.graceDays(), LocalDate.now()))
                .map(Open::owing).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new LedgerResponse(leaseId, RentEngine.money(owing.subtract(credit)), RentEngine.money(owing), RentEngine.money(credit), RentEngine.money(overdue), rows);
    }

    /** Arrears are overdue charges only; not-yet-due charges are current (R-ARR-02). Worst first. */
    public List<ArrearsRow> arrears(TenantId tenantId, LocalDate today) {
        int grace = settings(tenantId).graceDays();
        PropertyScopeService.Limit lim = scope.byLease(tenantId, "c.lease_id");
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT c.lease_id, l.lessee_name, l.lessee_email, (p.name || ' / ' || u.unit_number) AS unit, c.due_date,
                       c.amount - COALESCE(a.paid, 0) AS owing
                  FROM lease_transactions c
                  JOIN leases l ON l.id = c.lease_id AND l.deleted_at IS NULL
                  JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                  LEFT JOIN (SELECT charge_id, sum(amount) AS paid FROM lease_allocations WHERE reversed = FALSE AND tenant_id = ? GROUP BY charge_id) a ON a.charge_id = c.id
                 WHERE c.tenant_id = ? AND c.tx_type = 'CHARGE' AND c.reversed = FALSE AND c.amount - COALESCE(a.paid, 0) > 0
                """ + lim.sql(), argsOf(lim, tenantId.getValue(), tenantId.getValue()));
        Map<UUID, ArrearsAcc> by = new LinkedHashMap<>();
        for (Map<String, Object> m : rows) {
            ArrearsAcc acc = by.computeIfAbsent((UUID) m.get("lease_id"), k -> new ArrearsAcc((String) m.get("lessee_name"), (String) m.get("unit"), (String) m.get("lessee_email")));
            LocalDate due = toDate(m.get("due_date"));
            BigDecimal owing = (BigDecimal) m.get("owing");
            if (RentEngine.overdue(due, grace, today)) {
                acc.overdue = acc.overdue.add(owing);
                acc.oldest = Math.max(acc.oldest, RentEngine.daysOverdue(due, grace, today));
                if (acc.oldestDue == null || due.isBefore(acc.oldestDue)) acc.oldestDue = due;
            } else acc.current = acc.current.add(owing);
        }
        List<ArrearsRow> out = new ArrayList<>();
        by.forEach((id, a) -> { if (a.overdue.signum() > 0) out.add(new ArrearsRow(id, a.lessee, a.unit, a.email, RentEngine.money(a.overdue),
                RentEngine.money(a.current), a.oldest, RentEngine.bucket(a.oldestDue, today))); });
        out.sort(Comparator.comparingLong(ArrearsRow::oldestDaysOverdue).reversed());
        return out;
    }

    private static final class ArrearsAcc {
        final String lessee, unit, email; BigDecimal overdue = BigDecimal.ZERO, current = BigDecimal.ZERO; long oldest; LocalDate oldestDue;
        ArrearsAcc(String l, String u, String e) { lessee = l; unit = u; email = e; }
    }

    /** Charges, receipts, credits and VAT per month, and what is still open, so the ledger can be agreed to the general ledger (R-GL-04). */
    public List<ReconciliationRow> reconciliation(TenantId tenantId, int year) {
        PropertyScopeService.Limit lim = scope.byLease(tenantId, "t.lease_id");
        return jdbc.query("""
                SELECT to_char(t.tx_date, 'YYYY-MM') AS label,
                       COALESCE(sum(t.amount) FILTER (WHERE t.tx_type = 'CHARGE' AND t.reversed = FALSE), 0),
                       COALESCE(sum(t.amount) FILTER (WHERE t.tx_type = 'RECEIPT' AND t.reversed = FALSE), 0),
                       COALESCE(sum(t.amount) FILTER (WHERE t.tx_type = 'CREDIT' AND t.reversed = FALSE), 0),
                       COALESCE(sum(t.vat_amount) FILTER (WHERE t.tx_type = 'CHARGE' AND t.reversed = FALSE), 0)
                          - COALESCE(sum(t.vat_amount) FILTER (WHERE t.tx_type = 'CREDIT' AND t.reversed = FALSE), 0)
                  FROM lease_transactions t
                 WHERE t.tenant_id = ? AND extract(year FROM t.tx_date) = ?""" + lim.sql() + """

                 GROUP BY 1 ORDER BY 1
                """, (rs, i) -> {
            BigDecimal ch = rs.getBigDecimal(2), re = rs.getBigDecimal(3), cr = rs.getBigDecimal(4);
            return new ReconciliationRow(rs.getString(1), ch, re, cr, rs.getBigDecimal(5), ch.subtract(re).subtract(cr));
        }, argsOf(lim, tenantId.getValue(), year));
    }

    private static Object[] argsOf(PropertyScopeService.Limit lim, Object... first) {
        java.util.List<Object> all = new java.util.ArrayList<>(java.util.Arrays.asList(first));
        all.addAll(lim.args());
        return all.toArray();
    }

    // ── The monthly rent view ───────────────────────────────────────────────

    public record LegacyPayment(za.co.handyflow.platform.property.dto.PaymentResponse response, UUID chargeId) {}

    private static final String LEGACY_SQL = """
            SELECT p.id, p.lease_id, p.period_year, p.period_month, p.amount_due, p.amount_paid, p.due_date, p.paid_date, p.payment_method,
                   p.reference, p.status, p.created_at, p.charge_id
              FROM lease_payments p WHERE p.tenant_id = ? AND p.lease_id = ?
            """;

    private static final org.springframework.jdbc.core.RowMapper<LegacyPayment> LEGACY_MAPPER = (rs, i) -> new LegacyPayment(
            new za.co.handyflow.platform.property.dto.PaymentResponse(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getInt(4),
                    rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(5).subtract(rs.getBigDecimal(6)), rs.getDate(7).toLocalDate(),
                    rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate(), rs.getString(9), rs.getString(10), rs.getString(11),
                    rs.getTimestamp(12).toInstant()),
            rs.getObject(13, UUID.class));

    /** One monthly rent row of this landlord's lease, read fresh from the database. Not found for any other landlord or lease. */
    public LegacyPayment legacyPayment(TenantId tenantId, UUID leaseId, UUID paymentId) {
        List<LegacyPayment> rows = jdbc.query(LEGACY_SQL + " AND p.id = ?", LEGACY_MAPPER, tenantId.getValue(), leaseId, paymentId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Payment", paymentId.toString());
        return rows.get(0);
    }

    public za.co.handyflow.platform.property.dto.PaymentResponse paymentForCharge(TenantId tenantId, UUID leaseId, UUID chargeId) {
        List<LegacyPayment> rows = jdbc.query(LEGACY_SQL + " AND p.charge_id = ?", LEGACY_MAPPER, tenantId.getValue(), leaseId, chargeId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Payment", chargeId.toString());
        return rows.get(0).response();
    }

    // ── Keeping the rent view in step ───────────────────────────────────────

    /** Brings the per-month rent rows ({@code lease_payments}) in line with the ledger for the given charges. */
    void syncLegacy(TenantId tenantId, UUID leaseId, Collection<UUID> chargeIds, String notes) {
        if (chargeIds.isEmpty()) return;
        int grace = settings(tenantId).graceDays();
        for (UUID chargeId : chargeIds) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT c.period_year, c.period_month, c.amount, c.due_date, c.reversed,
                           COALESCE((SELECT sum(a.amount) FROM lease_allocations a WHERE a.charge_id = c.id AND a.reversed = FALSE), 0) AS alloc,
                           COALESCE((SELECT sum(a.amount) FROM lease_allocations a JOIN lease_transactions r ON r.id = a.receipt_id
                                      WHERE a.charge_id = c.id AND a.reversed = FALSE AND r.tx_type = 'CREDIT'), 0) AS credited,
                           (SELECT r.tx_date FROM lease_allocations a JOIN lease_transactions r ON r.id = a.receipt_id
                             WHERE a.charge_id = c.id AND a.reversed = FALSE AND r.tx_type = 'RECEIPT' ORDER BY r.tx_date DESC, r.created_at DESC LIMIT 1) AS last_paid,
                           (SELECT r.method FROM lease_allocations a JOIN lease_transactions r ON r.id = a.receipt_id
                             WHERE a.charge_id = c.id AND a.reversed = FALSE AND r.tx_type = 'RECEIPT' ORDER BY r.tx_date DESC, r.created_at DESC LIMIT 1) AS method,
                           (SELECT r.reference FROM lease_allocations a JOIN lease_transactions r ON r.id = a.receipt_id
                             WHERE a.charge_id = c.id AND a.reversed = FALSE AND r.tx_type = 'RECEIPT' ORDER BY r.tx_date DESC, r.created_at DESC LIMIT 1) AS reference
                      FROM lease_transactions c WHERE c.id = ? AND c.tenant_id = ? AND c.charge_type = 'RENT' AND c.period_year IS NOT NULL
                    """, chargeId, tenantId.getValue());
            if (rows.isEmpty()) continue;
            Map<String, Object> r = rows.get(0);
            if (Boolean.TRUE.equals(r.get("reversed"))) {
                jdbc.update("DELETE FROM lease_payments WHERE charge_id = ? AND tenant_id = ?", chargeId, tenantId.getValue());
                continue;
            }
            BigDecimal amount = (BigDecimal) r.get("amount"), alloc = (BigDecimal) r.get("alloc"), credited = (BigDecimal) r.get("credited");
            LocalDate due = toDate(r.get("due_date"));
            String status;
            if (alloc.compareTo(amount) >= 0) status = credited.compareTo(alloc) == 0 ? "WAIVED" : "PAID";
            else if (alloc.signum() > 0) status = RentEngine.overdue(due, grace, LocalDate.now()) ? "OVERDUE" : "PARTIAL";
            else status = RentEngine.overdue(due, grace, LocalDate.now()) ? "OVERDUE" : "PENDING";
            LocalDate lastPaid = toDate(r.get("last_paid"));
            jdbc.update("""
                    INSERT INTO lease_payments (tenant_id, lease_id, period_year, period_month, amount_due, amount_paid, due_date, paid_date,
                                                payment_method, reference, status, notes, charge_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT ON CONSTRAINT uq_payment_period DO UPDATE SET
                        amount_due = EXCLUDED.amount_due, amount_paid = EXCLUDED.amount_paid, due_date = EXCLUDED.due_date,
                        paid_date = EXCLUDED.paid_date, payment_method = EXCLUDED.payment_method, reference = EXCLUDED.reference,
                        status = EXCLUDED.status, charge_id = EXCLUDED.charge_id, updated_at = now(), version = lease_payments.version + 1
                    """, tenantId.getValue(), leaseId, r.get("period_year"), r.get("period_month"), amount, alloc, Date.valueOf(due),
                    lastPaid == null ? null : Date.valueOf(lastPaid), r.get("method"), r.get("reference"), status, notes, chargeId);
        }
    }

    // ── General ledger ──────────────────────────────────────────────────────

    private record Cached(Map<String, UUID> byCode, long at) {}
    private final Map<UUID, Cached> accountCache = new ConcurrentHashMap<>();

    private Map<String, UUID> accounts(TenantId tenantId) {
        Cached c = accountCache.get(tenantId.getValue());
        if (c != null && System.currentTimeMillis() - c.at() < 60_000) return c.byCode();
        Map<String, UUID> m = new HashMap<>();
        accountingFacade.getAccounts(tenantId).forEach(a -> m.put(a.accountCode(), a.id()));
        accountCache.put(tenantId.getValue(), new Cached(m, System.currentTimeMillis()));
        return m;
    }

    private void postJournal(TenantId tenantId, String kind, UUID txId, String chargeType, LocalDate date, String description, LeaseRow lease,
                             BigDecimal excl, BigDecimal vat, BigDecimal gross, UUID bankAccountId, boolean flip) {
        postJournal(tenantId, kind, txId, chargeType, date, description, lease, excl, vat, gross, bankAccountId, flip, kind);
    }

    /**
     * One journal per transaction, keyed by the transaction id, so a retry posts nothing new (R-GL-01). Accounts come from the
     * settings. {@code original} is the type being reversed (CHARGE, RECEIPT or CREDIT); the lines are the original's, turned round.
     * A failure is queued in Accounting where it shows up; it never rolls back the rent.
     */
    private void postJournal(TenantId tenantId, String kind, UUID txId, String chargeType, LocalDate date, String description, LeaseRow lease,
                             BigDecimal excl, BigDecimal vat, BigDecimal gross, UUID bankAccountId, boolean flip, String original) {
        if (seams != null && seams.skip(tenantId, "accounting", "property:ledger")) return;
        String key = PostingKeys.of("property", "tx-" + kind.toLowerCase(), txId);
        try {
            SettingsResponse s = settings(tenantId);
            Map<String, UUID> acc = accounts(tenantId);
            UUID ar = acc.get(s.arAccountCode());
            if (ar == null) { missing(tenantId, key, description, "receivables account " + s.arAccountCode()); return; }

            List<JournalLineRequest> lines = new ArrayList<>();
            String ref = lease.unitLabel() + " · " + lease.lessee();
            boolean receipt = "RECEIPT".equals(original);
            PropertyGlRules.Codes codes = new PropertyGlRules.Codes(s.arAccountCode(), s.rentAccountCode(), s.otherIncomeCode(), s.vatAccountCode(), s.depositAccountCode());
            List<PropertyGlRules.Line> glLines = PropertyGlRules.lines(original, flip, chargeType, excl, vat, gross, codes);
            for (int i = 0; i < glLines.size(); i++) {
                PropertyGlRules.Line gl = glLines.get(i);
                UUID account;
                if (PropertyGlRules.BANK.equals(gl.account())) {
                    account = bankAccountId == null ? null : accountingFacade.resolveBankAccountGL(tenantId, bankAccountId).orElse(null);
                    if (account == null) { missing(tenantId, key, description, "the bank account it was paid into"); return; }
                } else {
                    account = acc.get(gl.account());
                    if (account == null) { missing(tenantId, key, description, (i == 0 ? "receivables account " : i == 1 ? "income account " : "VAT account ") + gl.account()); return; }
                }
                String text = i == 0 || receipt ? ref : i == 1 ? description : "VAT " + description;
                lines.add(line(account, text, gl.amount(), gl.debit()));
            }
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(date, description == null || description.isBlank() ? kind : description,
                    txId.toString(), "MANUAL", lines);
            accountingFacade.postOnceOrRecord(tenantId, key, req);
        } catch (Exception e) {
            log.error("[Property] Journal for {} {} could not be posted: {}", kind, txId, e.getMessage(), e);
            try { accountingFacade.recordUnexpectedPostingFailure(tenantId, key, kind + " " + txId, e); } catch (Exception ignore) { /* already logged */ }
        }
    }

    private void missing(TenantId tenantId, String key, String summary, String what) {
        log.warn("[Property] Not posted: tenant={} is missing {}", tenantId, what);
        try { accountingFacade.recordPostingFailure(tenantId, key, String.valueOf(summary), "Missing in the chart of accounts: " + what); } catch (Exception ignore) { /* already logged */ }
    }

    private static JournalLineRequest line(UUID account, String text, BigDecimal amount, boolean debit) {
        return debit ? new JournalLineRequest(account, text, amount, null) : new JournalLineRequest(account, text, null, amount);
    }

    /** Keeps the lease's "deposit paid" flag true exactly when the deposit charge has been paid in full. */
    private void refreshDepositFlag(TenantId tenantId, UUID leaseId) {
        BigDecimal held = depositHeld(leaseId);
        jdbc.update("""
                UPDATE leases SET deposit_paid = (deposit_amount > 0 AND ? >= deposit_amount), version = version + 1, updated_at = now()
                 WHERE id = ? AND tenant_id = ? AND deposit_paid IS DISTINCT FROM (deposit_amount > 0 AND ? >= deposit_amount)
                """, held, leaseId, tenantId.getValue(), held);
    }

    /** Money received and matched to the lease's deposit charge (reversed receipts do not count). */
    public BigDecimal depositHeld(UUID leaseId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(sum(a.amount), 0) FROM lease_allocations a
                  JOIN lease_transactions c ON c.id = a.charge_id AND c.charge_type = 'DEPOSIT' AND c.tx_type = 'CHARGE' AND c.reversed = FALSE
                  JOIN lease_transactions r ON r.id = a.receipt_id AND r.tx_type = 'RECEIPT'
                 WHERE a.lease_id = ? AND a.reversed = FALSE
                """, BigDecimal.class, leaseId);
        return v == null ? BigDecimal.ZERO : v;
    }

    /** One line of a journal that is not a rent charge or receipt: a ledger account by code, or a bank account. */
    public record JLine(String accountCode, UUID bankAccountId, BigDecimal debit, BigDecimal credit, String text) {}

    /** Posts a balanced journal once, keyed by the event and id (deposit interest, deductions, refunds). A missing account is queued in Accounting. */
    public void postManual(TenantId tenantId, String event, UUID id, LocalDate date, String description, List<JLine> lines) {
        if (seams != null && seams.skip(tenantId, "accounting", "property:ledger")) return;
        String key = PostingKeys.of("property", event, id);
        try {
            Map<String, UUID> acc = accounts(tenantId);
            List<JournalLineRequest> out = new ArrayList<>();
            for (JLine l : lines) {
                UUID account;
                if (l.bankAccountId() != null) {
                    account = accountingFacade.resolveBankAccountGL(tenantId, l.bankAccountId()).orElse(null);
                    if (account == null) { missing(tenantId, key, description, "the bank account"); return; }
                } else {
                    account = acc.get(l.accountCode());
                    if (account == null) { missing(tenantId, key, description, "account " + l.accountCode()); return; }
                }
                out.add(new JournalLineRequest(account, l.text(), l.debit(), l.credit()));
            }
            accountingFacade.postOnceOrRecord(tenantId, key, new CreateJournalEntryRequest(date, description, id.toString(), "MANUAL", out));
        } catch (Exception e) {
            log.error("[Property] Journal {} {} could not be posted: {}", event, id, e.getMessage(), e);
            try { accountingFacade.recordUnexpectedPostingFailure(tenantId, key, event + " " + id, e); } catch (Exception ignore) { /* already logged */ }
        }
    }

    /** The bank account a payment out or in goes through: the one given, or the tenant's only one (see {@link #resolveBank}). */
    public UUID bankFor(TenantId tenantId, UUID requested) { return resolveBank(tenantId, requested); }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private void insertAllocation(TenantId tenantId, UUID leaseId, UUID receiptId, UUID chargeId, BigDecimal amount) {
        jdbc.update("INSERT INTO lease_allocations (tenant_id, lease_id, receipt_id, charge_id, amount) VALUES (?, ?, ?, ?, ?)",
                tenantId.getValue(), leaseId, receiptId, chargeId, amount);
    }

    private void lockLease(TenantId tenantId, UUID leaseId) {
        jdbc.queryForList("SELECT id FROM leases WHERE id = ? AND tenant_id = ? FOR UPDATE", leaseId, tenantId.getValue());
    }

    /**
     * Given: that one. Not given: the tenant's only bank account. Several and none chosen: refused, because a guess puts the money in
     * the wrong account. None, or Accounting switched off: no bank account (nothing is posted).
     */
    private UUID resolveBank(TenantId tenantId, UUID requested) {
        if (requested != null) return requested;
        if (seams != null && seams.skip(tenantId, "accounting", "property:rent-payment")) return null;
        List<za.co.handyflow.platform.accounting.dto.BankAccountResponse> list;
        try { list = accountingFacade.getBankAccounts(tenantId); }
        catch (Exception e) { log.warn("[Property] Could not list bank accounts for tenant={}: {}", tenantId, e.getMessage()); return null; }
        if (list == null || list.isEmpty()) return null;
        if (list.size() == 1) return list.get(0).id();
        throw bad("Choose the bank account the money was paid into.", "BANK_ACCOUNT_REQUIRED");
    }

    static String chargeType(String t) {
        String v = t == null ? "" : t.trim().toUpperCase();
        if (!Set.of("RENT", "DEPOSIT", "PARKING", "UTILITIES", "LEVY", "LATE_FEE", "INTEREST", "OPEX", "TURNOVER", "OTHER").contains(v))
            throw bad("Unknown charge type.", "CHARGE_TYPE");
        return v;
    }

    private static String vatOrNull(String v) {
        if (v == null || v.isBlank()) return null;
        String u = v.trim().toUpperCase();
        if (!u.equals("EXEMPT") && !u.equals("STANDARD")) throw bad("VAT treatment is EXEMPT or STANDARD.", "VAT");
        return u;
    }

    private static HandyFlowException bad(String msg, String code) { return new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code); }

    private static LocalDate toDate(Object o) {
        if (o == null) return null;
        if (o instanceof java.sql.Date d) return d.toLocalDate();
        if (o instanceof LocalDate d) return d;
        return LocalDate.parse(o.toString().substring(0, 10));
    }
}
