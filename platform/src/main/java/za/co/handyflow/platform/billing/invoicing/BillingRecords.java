package za.co.handyflow.platform.billing.invoicing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.billing.invoicing.SubscriptionEvents.Actor;
import za.co.handyflow.platform.payments.Payments;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What already happened with a company's subscription: every change, and every invoice, credit note, payment and refund. */
@Service
@RequiredArgsConstructor
public class BillingRecords {

    private static final int MOST = 100;

    public record Page<T>(List<T> items, int total) {}

    /** @param who the colleague's name; "HandyFlow" for staff and for what the system did @param monthlyChange before VAT, null when the price did not change */
    public record Event(UUID id, Instant at, String kind, String moduleKey, String who, String actor, String reason, JsonNode before, JsonNode after, String monthlyChange) {}

    /**
     * @param kind    INVOICE, CREDIT_NOTE, PAYMENT or REFUND @param total VAT included @param vat null for money that moved @param balance what is still to pay, for an invoice
     * @param about   the invoice it belongs to, for the other kinds @param pdf address of the document, or null
     */
    public record Document(String kind, UUID id, String number, Instant at, String total, String vat, String status, String balance, String dueDate, String about, String method, String pdf) {}

    private final JdbcTemplate jdbc;
    private final Payments payments;
    private final SubscriptionEvents events;
    private final ObjectMapper json;

    public Page<Event> history(UUID tenant, int page, int size) {
        int n = size(size);
        List<Event> items = jdbc.query("""
                SELECT e.id, e.created_at, e.kind, e.module_key, e.actor_kind, e.reason, e.before::text AS before, e.after::text AS after, e.monthly_change, trim(concat(u.first_name, ' ', u.last_name)) AS who
                  FROM subscription_events e LEFT JOIN users u ON u.id = e.actor_id AND u.tenant_id = e.tenant_id AND e.actor_kind = 'CUSTOMER'
                 WHERE e.tenant_id = ? ORDER BY e.created_at DESC, e.id LIMIT ? OFFSET ?
                """, (rs, i) -> {
            String actor = rs.getString("actor_kind"), who = rs.getString("who");
            BigDecimal change = rs.getBigDecimal("monthly_change");
            return new Event(rs.getObject("id", UUID.class), rs.getTimestamp("created_at").toInstant(), rs.getString("kind"), rs.getString("module_key"),
                    !"CUSTOMER".equals(actor) ? "HandyFlow" : who == null || who.isBlank() ? "Someone who has left" : who, actor, rs.getString("reason"), tree(rs.getString("before")), tree(rs.getString("after")),
                    change == null || change.signum() == 0 ? null : InvoiceMath.cents(change).toPlainString());
        }, tenant, n, offset(page, n));
        return new Page<>(items, jdbc.queryForObject("SELECT count(*) FROM subscription_events WHERE tenant_id = ?", Integer.class, tenant));
    }

    private static final String DOCUMENTS = """
            SELECT 'INVOICE' AS kind, i.id, i.invoice_number AS number, COALESCE(i.sent_at, i.created_at) AS at, i.total, i.vat_amount AS vat, i.status, i.total - i.amount_paid - i.amount_credited AS balance, i.due_date,
                   NULL AS about, NULL AS method
              FROM billing_invoices i WHERE i.tenant_id = ? AND i.status IN ('SENT', 'PAID', 'CREDITED')
            UNION ALL
            SELECT 'CREDIT_NOTE', c.id, c.credit_number, c.decided_at, c.total, c.vat_amount, c.status, NULL, NULL, i.invoice_number, NULL
              FROM billing_credit_notes c JOIN billing_invoices i ON i.id = c.invoice_id WHERE c.tenant_id = ? AND c.status = 'APPROVED'
            UNION ALL
            SELECT 'PAYMENT', p.id, p.reference, p.received_on::timestamp AT TIME ZONE 'Africa/Johannesburg', p.amount, NULL, 'RECEIVED', NULL, NULL, i.invoice_number, p.method
              FROM billing_payments p JOIN billing_invoices i ON i.id = p.invoice_id WHERE p.tenant_id = ?
            """;

    /** One list, newest first. Refunds are kept by payments, so they are put between the rest here. */
    public Page<Document> documents(UUID tenant, int page, int size) {
        int n = size(size), from = offset(page, n);
        List<Document> all = new ArrayList<>(jdbc.query("SELECT * FROM (" + DOCUMENTS + ") d ORDER BY at DESC, number DESC LIMIT ?", (rs, i) -> {
            String kind = rs.getString("kind");
            UUID id = rs.getObject("id", UUID.class);
            return new Document(kind, id, rs.getString("number"), rs.getTimestamp("at").toInstant(), text(rs.getBigDecimal("total")), text(rs.getBigDecimal("vat")), rs.getString("status"), text(rs.getBigDecimal("balance")),
                    rs.getDate("due_date") == null ? null : rs.getDate("due_date").toString(), rs.getString("about"), rs.getString("method"),
                    switch (kind) { case "INVOICE" -> "/api/v1/billing/invoices/" + id + "/pdf"; case "CREDIT_NOTE" -> "/api/v1/billing/credit-notes/" + id + "/pdf"; default -> null; });
        }, tenant, tenant, tenant, from + n));
        List<Payments.Refund> refunds = payments.refunds(tenant);
        for (Payments.Refund r : refunds) {
            List<String> about = r.ownerId() == null ? List.of() : jdbc.queryForList("SELECT invoice_number FROM billing_invoices WHERE id = ? AND tenant_id = ?", String.class, r.ownerId(), tenant);
            all.add(new Document("REFUND", r.id(), null, r.at(), text(r.amount()), null, r.done() ? "DONE" : "PENDING", null, null, about.isEmpty() ? null : about.get(0), "CARD", null));
        }
        all.sort(Comparator.comparing(Document::at).reversed());
        int total = jdbc.queryForObject("SELECT count(*) FROM (" + DOCUMENTS + ") d", Integer.class, tenant, tenant, tenant) + refunds.size();
        return new Page<>(all.stream().skip(from).limit(n).toList(), total);
    }

    /** Asked after a removal, never before it. The events cannot be changed, so it is an event of its own. */
    public void removalReason(UUID tenant, UUID changeId, String reason, UUID user) {
        List<Map<String, Object>> found = jdbc.queryForList("SELECT module_key FROM billing_changes WHERE id = ? AND tenant_id = ? AND kind = 'REMOVE_MODULE'", changeId, tenant);
        if (found.isEmpty()) throw new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        events.write(tenant, "REMOVAL_REASON", (String) found.get(0).get("module_key"), Actor.CUSTOMER, user, reason.strip(), null, null, null);
    }

    private JsonNode tree(String s) {
        try { return s == null ? null : json.readTree(s); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    private static String text(BigDecimal amount) { return amount == null ? null : InvoiceMath.cents(amount).toPlainString(); }

    private static int size(int size) { return Math.min(Math.max(size, 1), MOST); }

    private static int offset(int page, int n) { return Math.min(Math.max(page, 0), 1000) * n; }
}
