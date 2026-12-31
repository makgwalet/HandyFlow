package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.billing.invoicing.BillingLine.Kind;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Makes invoices. The only code that inserts into billing_invoices.
 *
 * One transaction per company. It first locks the company's subscription row, so an invoice and a subscription change never cross. Two servers, or
 * a run that is repeated, cannot make a second invoice: ux_billing_invoices_month allows one per company and month.
 */
@Service
@RequiredArgsConstructor
public class InvoiceEngine {

    public record Actor(UUID id, String email) {
        static final Actor SYSTEM = new Actor(PlatformStaffFacade.SYSTEM_ID, PlatformStaffFacade.SYSTEM_EMAIL);
    }

    /** @param id null when there was nothing to charge */
    public record Made(UUID id, String number, BigDecimal total) {
        static final Made NOTHING = new Made(null, null, BigDecimal.ZERO);
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final BillingStateReader reader;
    private final TierBillingFacade tiers;
    private final BillingSettings settings;
    private final PlatformStaffFacade staff;
    private final Clock clock;
    private final UsageCounting counting;

    /** The draft invoice for a month. Refuses with INVOICE_EXISTS when the company has one, and with USAGE_MISSING when last month was not counted. */
    public Made monthly(UUID tenant, YearMonth month, Actor by) {
        return tx.execute(s -> {
            lock(tenant);
            List<String> already = jdbc.queryForList("SELECT invoice_number FROM billing_invoices WHERE tenant_id = ? AND kind = 'MONTHLY' AND period_start = ? AND status <> 'VOID'",
                    String.class, tenant, month.atDay(1));
            if (!already.isEmpty()) throw exists(already.get(0));
            counting.requireCounted(tenant, month.minusMonths(1));
            return save(tenant, "MONTHLY", month.atDay(1), null, InvoiceLines.monthly(reader.forMonth(tenant, month), month), by);
        });
    }

    /** The invoice for a change made during a month. Joins the caller's transaction, which holds the lock. */
    Made forChange(UUID tenant, UUID changeId, LocalDate today, Actor by) {
        BillingState state = reader.today(tenant, today);
        return save(tenant, "CHANGE", today, changeId, InvoiceLines.owed(state, today.plusDays(1)), by);
    }

    /** Waits for any other billing work on the same company. */
    void lock(UUID tenant) {
        List<UUID> found = jdbc.queryForList("SELECT id FROM subscriptions WHERE tenant_id = ? FOR UPDATE", UUID.class, tenant);
        if (found.isEmpty()) throw new HandyFlowException("This company has no subscription", HttpStatus.NOT_FOUND, "NO_SUBSCRIPTION");
    }

    private Made save(UUID tenant, String kind, LocalDate start, UUID changeId, List<BillingLine> lines, Actor by) {
        BigDecimal vatRate = reader.vatFraction();
        InvoiceMath.Totals t = InvoiceMath.totals(lines, vatRate);
        if (t.incVat().signum() == 0) return Made.NOTHING;   // free core only, trials, or a year already paid
        LocalDate today = today();
        Map<String, Object> company = jdbc.queryForMap("SELECT name, COALESCE(NULLIF(billing_email, ''), email) AS email, vat_number FROM tenants WHERE id = ?", tenant);
        UUID id = UUID.randomUUID();
        String number = String.format("HF-INV-%d-%04d", today.getYear(), jdbc.queryForObject("SELECT nextval('admin_invoice_seq')", Long.class));
        Timestamp now = Timestamp.from(clock.instant());
        try {
            jdbc.update("""
                INSERT INTO billing_invoices (id, invoice_number, tenant_id, tenant_name, tenant_email, tenant_vat_number, kind, period_start, period_label, subtotal, vat_rate, vat_amount,
                                              total, status, due_date, change_id, created_by, created_by_email, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?, ?, ?)
                """, id, number, tenant, company.get("name"), company.get("email"), company.get("vat_number"), kind, start, YearMonth.from(start).format(InvoiceLines.MONTH),
                    t.exVat(), vatRate, t.vat(), t.incVat(), today.plusDays(settings.dueDays()), changeId, by.id(), by.email(), now, now);
        } catch (DuplicateKeyException e) {
            throw exists(null);
        }
        int n = 0;
        for (BillingLine l : lines) {
            jdbc.update("""
                INSERT INTO billing_invoice_lines (invoice_id, line_no, kind, module_key, tier_code, description, quantity, unit_price, gross, discount_pct, discount_amount, discount_source,
                                                   net, billed_every, period_from, period_to, source_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, ++n, l.kind().name(), l.moduleKey(), l.tierCode(), cut(l.description(), 300), l.quantity(), l.unitPrice(), l.gross(), l.discountPct(), l.discountAmount(),
                    l.discountSource() == null ? null : cut(l.discountSource(), 250), l.net(), l.every().name(), l.from(), l.to(), l.sourceId());
        }
        settle(id, lines);
        staff.audit(by.id(), by.email(), "GENERATE_INVOICE", "INVOICE", id.toString(), number, Map.of("tenant", String.valueOf(company.get("name")), "kind", kind, "total", t.incVat().toPlainString()));
        return new Made(id, number, t.incVat());
    }

    /** Marks what the one-off lines settle, so it is charged once. voided() is the way back. */
    private void settle(UUID invoice, List<BillingLine> lines) {
        List<UUID> sources = lines.stream().filter(l -> l.kind() == Kind.PRORATION).map(BillingLine::sourceId).filter(Objects::nonNull).toList();
        List<UUID> upgrades = new ArrayList<>();
        for (UUID source : sources) {
            if (jdbc.update("UPDATE billing_unbilled_periods SET invoice_id = ? WHERE id = ? AND invoice_id IS NULL", invoice, source) == 0) upgrades.add(source);
        }
        tiers.markCharged(upgrades);
    }

    /** What a voided invoice had settled is owed again. */
    void voided(UUID invoice) {
        jdbc.update("UPDATE billing_unbilled_periods SET invoice_id = NULL WHERE invoice_id = ?", invoice);
        tiers.markNotCharged(jdbc.queryForList("SELECT source_id FROM billing_invoice_lines WHERE invoice_id = ? AND kind = 'PRORATION' AND source_id IS NOT NULL", UUID.class, invoice));
    }

    LocalDate today() { return LocalDate.ofInstant(clock.instant(), BusinessTime.DEFAULT_ZONE); }

    private static HandyFlowException exists(String number) {
        return new HandyFlowException("This company already has an invoice for that month" + (number == null ? "" : " (" + number + ")") + ". Void it first to make a new one.",
                HttpStatus.CONFLICT, "INVOICE_EXISTS");
    }

    private static String cut(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }
}
