package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What happens to an invoice after it is made: sent, paid, credited or voided. InvoiceEngine makes them. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionInvoices {

    /** Column names stay those of the old invoice list, which the staff portal reads. */
    private static final String COLUMNS = """
            i.id, i.invoice_number, i.tenant_id, i.tenant_name, i.tenant_email, i.kind, i.period_start, i.period_label, i.subtotal, i.vat_rate, i.vat_amount, i.total,
            i.amount_paid, i.amount_credited, i.total - i.amount_paid - i.amount_credited AS balance, i.status, i.sent_at, i.paid_at, i.due_date, i.imported,
            i.created_by_email AS generated_by_email, i.created_at""";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final InvoiceEngine engine;
    private final Overdue overdue;
    private final BillingSettings settings;
    private final EmailService email;
    private final DocumentRenderer renderer;
    private final PlatformStaffFacade staff;
    private final Clock clock;

    // ── Reading ──────────────────────────────────────────────────────────────────

    public List<Map<String, Object>> list(String slug, String status, int page, int size) {
        StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + ", t.slug AS tenant_slug FROM billing_invoices i JOIN tenants t ON t.id = i.tenant_id WHERE TRUE");
        List<Object> args = new ArrayList<>();
        if (slug != null && !slug.isBlank()) { sql.append(" AND t.slug = ?"); args.add(slug); }
        if (status != null && !status.isBlank()) { sql.append(" AND i.status = ?"); args.add(status); }
        return page(sql, args, page, size);
    }

    /** A company sees its invoices once they are sent. A draft is not an invoice yet, and a void one never was. */
    public List<Map<String, Object>> forCompany(UUID tenant, int page, int size) {
        return page(new StringBuilder("SELECT " + COLUMNS + " FROM billing_invoices i WHERE i.tenant_id = ? AND i.status IN ('SENT', 'PAID', 'CREDITED')"), new ArrayList<>(List.of(tenant)), page, size);
    }

    private List<Map<String, Object>> page(StringBuilder sql, List<Object> args, int page, int size) {
        int n = Math.min(Math.max(size, 1), 200);
        sql.append(" ORDER BY i.created_at DESC, i.invoice_number DESC LIMIT ? OFFSET ?");
        args.add(n);
        args.add(Math.max(page, 0) * n);
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public Map<String, Object> get(UUID id) {
        Map<String, Object> inv = new java.util.LinkedHashMap<>(one("SELECT " + COLUMNS + ", t.slug AS tenant_slug FROM billing_invoices i JOIN tenants t ON t.id = i.tenant_id WHERE i.id = ?", id));
        inv.put("lines", jdbc.queryForList("""
            SELECT line_no, kind, module_key, tier_code, description, quantity, unit_price, gross, discount_pct, discount_amount, discount_source, net, period_from, period_to
              FROM billing_invoice_lines WHERE invoice_id = ? ORDER BY line_no""", id));
        inv.put("payments", jdbc.queryForList("SELECT id, amount, method, reference, received_on, created_at FROM billing_payments WHERE invoice_id = ? ORDER BY created_at", id));
        inv.put("creditNotes", jdbc.queryForList("SELECT id, credit_number, subtotal, vat_amount, total, reason, status, requested_at, decided_at, self_approved FROM billing_credit_notes WHERE invoice_id = ? ORDER BY requested_at", id));
        return inv;
    }

    public byte[] pdf(UUID id) { return pdf(one("SELECT " + COLUMNS + ", i.pdf, i.tenant_vat_number FROM billing_invoices i WHERE i.id = ?", id)); }

    /** 404 for another company's invoice, and for a draft. */
    public byte[] pdfForCompany(UUID tenant, UUID id) {
        return pdf(one("SELECT " + COLUMNS + ", i.pdf, i.tenant_vat_number FROM billing_invoices i WHERE i.id = ? AND i.tenant_id = ? AND i.status IN ('SENT', 'PAID', 'CREDITED')", id, tenant));
    }

    /** 404 for another company's credit note, and for one that was not approved. */
    public byte[] creditNotePdfForCompany(UUID tenant, UUID id) {
        Map<String, Object> c = one("""
            SELECT c.credit_number, c.reason, c.subtotal, c.vat_amount, c.total, c.decided_at, i.invoice_number, i.tenant_name, i.tenant_email, i.tenant_vat_number, i.vat_rate
              FROM billing_credit_notes c JOIN billing_invoices i ON i.id = c.invoice_id WHERE c.id = ? AND c.tenant_id = ? AND c.status = 'APPROVED'""", id, tenant);
        return render(PlatformInvoiceModel.creditNote((String) c.get("credit_number"), (String) c.get("invoice_number"), (String) c.get("reason"), (String) c.get("tenant_name"), (String) c.get("tenant_email"),
                (String) c.get("tenant_vat_number"), ((Timestamp) c.get("decided_at")).toInstant().atZone(BusinessTime.DEFAULT_ZONE).toLocalDate(), (BigDecimal) c.get("subtotal"), (BigDecimal) c.get("vat_amount"),
                ((BigDecimal) c.get("vat_rate")).movePointRight(2), (BigDecimal) c.get("total")));
    }

    /** The PDF is kept when the invoice is sent; a draft is drawn fresh each time. */
    private byte[] pdf(Map<String, Object> inv) {
        byte[] kept = (byte[]) inv.get("pdf");
        return kept != null ? kept : draw(inv, inv.get("sent_at") == null ? engine.today() : ((Timestamp) inv.get("sent_at")).toInstant().atZone(BusinessTime.DEFAULT_ZONE).toLocalDate(), date(inv.get("due_date")));
    }

    // ── Making and sending ───────────────────────────────────────────────────────

    public Map<String, Object> generate(String slug, int year, int month, Actor by) {
        List<UUID> t = jdbc.queryForList("SELECT id FROM tenants WHERE slug = ?", UUID.class, slug);
        if (t.isEmpty()) throw new HandyFlowException("Tenant not found: " + slug, HttpStatus.NOT_FOUND, "NOT_FOUND");
        java.time.YearMonth m;
        try { m = java.time.YearMonth.of(year, month); } catch (java.time.DateTimeException e) { throw bad("Not a month: " + year + "-" + month, "MONTH_INVALID"); }
        if (m.isAfter(java.time.YearMonth.from(engine.today()).plusMonths(1))) throw bad("Only this month, next month or an earlier one can be invoiced", "MONTH_TOO_FAR");
        InvoiceEngine.Made made = engine.monthly(t.get(0), m, by);
        if (made.id() == null) throw bad("There is nothing to charge this company for in that month", "NOTHING_TO_CHARGE");
        return get(made.id());
    }

    /** DRAFT to SENT. The days to pay count from today, however long the draft waited. A sent invoice can be mailed again and does not change. */
    public void send(UUID id, Actor by) {
        Map<String, Object> mail = tx.execute(s -> {
            Map<String, Object> inv = lockInvoice(id);
            String status = (String) inv.get("status");
            if ("VOID".equals(status)) throw bad("Cannot send a voided invoice", "INVOICE_VOIDED");
            if ("DRAFT".equals(status)) {
                LocalDate today = engine.today(), due = today.plusDays(settings.dueDays());
                jdbc.update("UPDATE billing_invoices SET status = 'SENT', sent_at = ?, due_date = ?, pdf = ?, updated_at = ? WHERE id = ?", now(), due, draw(inv, today, due), now(), id);
            }
            staff.audit(by.id(), by.email(), "SEND_INVOICE", "INVOICE", id.toString(), (String) inv.get("invoice_number"), Map.of("sentTo", String.valueOf(inv.get("tenant_email"))));
            return inv;
        });
        // After the commit: a mail server that is down must not turn a sent invoice back into a draft, and it can be sent again.
        String number = (String) mail.get("invoice_number"), period = (String) mail.get("period_label");
        email.send((String) mail.get("tenant_email"), "HandyFlow Invoice " + number + " \u2014 " + period,
                EmailTemplates.subscriptionInvoiceEmail((String) mail.get("tenant_name"), number, period, DocumentFormat.money((BigDecimal) mail.get("balance"))));
    }

    // ── Payment ──────────────────────────────────────────────────────────────────

    public void markPaid(UUID id, Actor by) { pay(id, null, "EFT", null, null, null, by); }

    /**
     * Records money received. Null amount = the whole balance. The same key twice is one payment. When nothing overdue is left the company is restored,
     * whatever stage it had reached.
     */
    public void pay(UUID id, BigDecimal amount, String method, String reference, LocalDate receivedOn, String key, Actor by) {
        tx.executeWithoutResult(s -> {
            Map<String, Object> inv = lockInvoice(id);
            if (key != null && jdbc.queryForObject("SELECT count(*) FROM billing_payments WHERE invoice_id = ? AND idempotency_key = ?", Integer.class, id, key) > 0) return;
            String status = (String) inv.get("status");
            if ("PAID".equals(status) || "CREDITED".equals(status)) throw new HandyFlowException("This invoice is already settled", HttpStatus.CONFLICT, "ALREADY_PAID");
            if (!"SENT".equals(status)) throw bad("Only a sent invoice can be paid", "INVOICE_NOT_SENT");
            BigDecimal balance = (BigDecimal) inv.get("balance"), paid = amount == null ? balance : amount.setScale(2, RoundingMode.HALF_UP);
            if (paid.signum() <= 0) throw bad("The amount must be more than zero", "AMOUNT_INVALID");
            if (paid.compareTo(balance) > 0) throw bad("The balance is R" + balance + ". Record the rest against another invoice", "AMOUNT_TOO_HIGH");
            LocalDate on = receivedOn == null ? engine.today() : receivedOn;
            if (on.isAfter(engine.today())) throw bad("The date received cannot be in the future", "DATE_INVALID");
            UUID tenant = (UUID) inv.get("tenant_id");
            jdbc.update("INSERT INTO billing_payments (tenant_id, invoice_id, amount, method, reference, received_on, idempotency_key, recorded_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    tenant, id, paid, method == null ? "EFT" : method, reference, on, key, by.id(), now());
            boolean settled = paid.compareTo(balance) == 0;
            jdbc.update("UPDATE billing_invoices SET amount_paid = amount_paid + ?, status = ?, paid_at = ?, updated_at = ? WHERE id = ?", paid, settled ? "PAID" : "SENT", settled ? now() : null, now(), id);
            staff.audit(by.id(), by.email(), settled ? "MARK_INVOICE_PAID" : "RECORD_PAYMENT", "INVOICE", id.toString(), (String) inv.get("invoice_number"), Map.of("amount", paid.toPlainString()));
            overdue.settle(tenant, by);
            staff.tell("INVOICE_PAID", "Payment received: " + inv.get("invoice_number"), inv.get("tenant_name") + " paid R" + paid, tenant);
        });
    }

    /** What it charged for is owed again and goes onto the next invoice. An invoice with a payment or credit note cannot be voided. */
    public void voidInvoice(UUID id, Actor by) {
        tx.executeWithoutResult(s -> {
            Map<String, Object> inv = lockInvoice(id);
            if ("VOID".equals(inv.get("status"))) return;
            if (!List.of("DRAFT", "SENT").contains(inv.get("status")) || ((BigDecimal) inv.get("amount_paid")).signum() > 0 || ((BigDecimal) inv.get("amount_credited")).signum() > 0)
                throw bad("An invoice with a payment or credit note cannot be voided. Use a credit note", "ALREADY_PAID");
            jdbc.update("UPDATE billing_invoices SET status = 'VOID', updated_at = ? WHERE id = ?", now(), id);
            engine.voided(id);
            staff.audit(by.id(), by.email(), "VOID_INVOICE", "INVOICE", id.toString(), (String) inv.get("invoice_number"), null);
            overdue.settle((UUID) inv.get("tenant_id"), by);
        });
    }

    // ── Credit notes ─────────────────────────────────────────────────────────────

    /** @param amountExVat null = everything still owed. A second person approves it. */
    public UUID requestCredit(UUID invoiceId, BigDecimal amountExVat, String reason, Actor by) {
        if (reason == null || reason.strip().length() < 10) throw bad("Give a reason of at least 10 characters", "REASON_REQUIRED");
        return tx.execute(s -> {
            Map<String, Object> inv = lockInvoice(invoiceId);
            if (!"SENT".equals(inv.get("status"))) throw bad("Only a sent, unpaid invoice can be credited. Void a draft instead", "INVOICE_NOT_SENT");
            BigDecimal waiting = jdbc.queryForObject("SELECT COALESCE(SUM(total), 0) FROM billing_credit_notes WHERE invoice_id = ? AND status = 'REQUESTED'", BigDecimal.class, invoiceId);
            BigDecimal open = ((BigDecimal) inv.get("balance")).subtract(waiting);
            InvoiceMath.Totals t;
            if (amountExVat == null) {
                BigDecimal ex = open.divide(BigDecimal.ONE.add((BigDecimal) inv.get("vat_rate")), 2, RoundingMode.HALF_UP);
                t = new InvoiceMath.Totals(ex, open.subtract(ex), open);
            } else t = InvoiceMath.totals(amountExVat, (BigDecimal) inv.get("vat_rate"));
            if (t.incVat().signum() <= 0) throw bad("There is nothing left to credit", "AMOUNT_INVALID");
            if (t.incVat().compareTo(open) > 0) throw bad("At most R" + open + " including VAT can still be credited", "AMOUNT_TOO_HIGH");
            UUID id = UUID.randomUUID();
            String number = String.format("HF-CN-%d-%04d", engine.today().getYear(), jdbc.queryForObject("SELECT nextval('billing_credit_note_seq')", Long.class));
            jdbc.update("INSERT INTO billing_credit_notes (id, credit_number, invoice_id, tenant_id, subtotal, vat_amount, total, reason, requested_by, requested_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    id, number, invoiceId, inv.get("tenant_id"), t.exVat(), t.vat(), t.incVat(), reason.strip(), by.id(), now());
            staff.audit(by.id(), by.email(), "REQUEST_CREDIT_NOTE", "CREDIT_NOTE", id.toString(), number, Map.of("invoice", inv.get("invoice_number"), "total", t.incVat().toPlainString()));
            return id;
        });
    }

    /** Nobody approves their own request, unless they are the only person who can approve money; then it is marked as such. */
    public void decideCredit(UUID id, boolean approve, Actor by) {
        tx.executeWithoutResult(s -> {
            Map<String, Object> found = one("SELECT invoice_id FROM billing_credit_notes WHERE id = ?", id);
            Map<String, Object> inv = lockInvoice((UUID) found.get("invoice_id"));
            Map<String, Object> c = one("SELECT credit_number, invoice_id, tenant_id, total, status, requested_by FROM billing_credit_notes WHERE id = ? FOR UPDATE", id);
            if (!"REQUESTED".equals(c.get("status"))) throw new HandyFlowException("This credit note was already decided", HttpStatus.CONFLICT, "ALREADY_DECIDED");
            boolean own = by.id().equals(c.get("requested_by"));
            if (approve && own && staff.peopleWhoMayApproveMoney() > 1) throw new HandyFlowException("Someone else must approve a credit note you asked for", HttpStatus.FORBIDDEN, "SEGREGATION_OF_DUTIES");
            jdbc.update("UPDATE billing_credit_notes SET status = ?, decided_by = ?, decided_at = ?, self_approved = ? WHERE id = ?", approve ? "APPROVED" : "REJECTED", by.id(), now(), approve && own, id);
            staff.audit(by.id(), by.email(), approve ? "APPROVE_CREDIT_NOTE" : "REJECT_CREDIT_NOTE", "CREDIT_NOTE", id.toString(), (String) c.get("credit_number"), Map.of("selfApproved", approve && own));
            if (!approve) return;
            BigDecimal total = (BigDecimal) c.get("total"), left = ((BigDecimal) inv.get("balance")).subtract(total);
            if (left.signum() < 0) throw new HandyFlowException("The invoice was paid in the meantime; only R" + inv.get("balance") + " is still owed", HttpStatus.CONFLICT, "AMOUNT_TOO_HIGH");
            String status = left.signum() > 0 ? "SENT" : ((BigDecimal) inv.get("amount_paid")).signum() > 0 ? "PAID" : "CREDITED";
            jdbc.update("UPDATE billing_invoices SET amount_credited = amount_credited + ?, status = ?, updated_at = ? WHERE id = ?", total, status, now(), c.get("invoice_id"));
            overdue.settle((UUID) c.get("tenant_id"), by);
        });
    }

    // ── Meter readings ───────────────────────────────────────────────────────────

    /** How many field workers were active in a month, until their own sign-in can be counted. The next monthly invoice uses it. */
    public void recordActiveWorkers(String slug, java.time.YearMonth month, int count, Actor by) {
        if (count < 0) throw bad("The number cannot be negative", "QUANTITY_NEGATIVE");
        int n = jdbc.update("""
            INSERT INTO billing_meter_readings (tenant_id, meter, period, quantity, recorded_by, recorded_at) SELECT id, 'ACTIVE_WORKERS', ?, ?, ?, ? FROM tenants WHERE slug = ?
            ON CONFLICT (tenant_id, meter, period) DO UPDATE SET quantity = EXCLUDED.quantity, recorded_by = EXCLUDED.recorded_by, recorded_at = EXCLUDED.recorded_at
            """, month.toString(), count, by.id(), now(), slug);
        if (n == 0) throw new HandyFlowException("Tenant not found: " + slug, HttpStatus.NOT_FOUND, "NOT_FOUND");
        staff.audit(by.id(), by.email(), "RECORD_ACTIVE_WORKERS", "TENANT", slug, slug, Map.of("month", month.toString(), "count", count));
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    /** The company's subscription row first, then the invoice: the same order as InvoiceEngine and Overdue, so they never wait for each other in a circle. */
    private Map<String, Object> lockInvoice(UUID id) {
        UUID tenant = (UUID) one("SELECT tenant_id FROM billing_invoices WHERE id = ?", id).get("tenant_id");
        jdbc.queryForList("SELECT id FROM subscriptions WHERE tenant_id = ? FOR UPDATE", UUID.class, tenant);
        return one("SELECT " + COLUMNS + ", i.tenant_vat_number FROM billing_invoices i WHERE i.id = ? FOR UPDATE", id);
    }

    private Map<String, Object> one(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        if (rows.isEmpty()) throw new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return rows.get(0);
    }

    private byte[] draw(Map<String, Object> inv, LocalDate issued, LocalDate due) {
        List<PlatformInvoiceModel.Charge> lines = jdbc.query("SELECT kind, description, gross, discount_pct, discount_amount, discount_source FROM billing_invoice_lines WHERE invoice_id = ? ORDER BY line_no",
                (rs, i) -> new PlatformInvoiceModel.Charge(rs.getString(2), "TRIAL".equals(rs.getString(1)), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6)), inv.get("id"));
        PlatformInvoiceModel doc = PlatformInvoiceModel.build((String) inv.get("invoice_number"), (String) inv.get("tenant_name"), (String) inv.get("tenant_email"), (String) inv.get("tenant_vat_number"),
                (String) inv.get("period_label"), issued, due, lines, (BigDecimal) inv.get("subtotal"), (BigDecimal) inv.get("vat_amount"), ((BigDecimal) inv.get("vat_rate")).movePointRight(2), (BigDecimal) inv.get("total"));
        List<String> order = jdbc.queryForList("SELECT purchase_order_number FROM tenants WHERE id = ? AND purchase_order_number IS NOT NULL", String.class, inv.get("tenant_id"));
        return render(order.isEmpty() || Boolean.TRUE.equals(inv.get("imported")) ? doc : doc.withCustomerOrder(order.get(0)));
    }

    private byte[] render(PlatformInvoiceModel doc) {
        try {
            return renderer.pdf("platform-invoice", Map.of("doc", doc, "brand", DocumentBranding.of("HandyFlow", "NAVY", null, "", false)));
        } catch (Exception e) {
            log.error("PDF generation failed for {}", doc.number(), e);
            throw new HandyFlowException("PDF generation failed", HttpStatus.INTERNAL_SERVER_ERROR, "PDF_ERROR");
        }
    }

    private Timestamp now() { return Timestamp.from(clock.instant()); }

    private static LocalDate date(Object column) { return column instanceof Date d ? d.toLocalDate() : (LocalDate) column; }

    private static HandyFlowException bad(String msg, String code) { return new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code); }
}
