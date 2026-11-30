package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceActivityRules;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceActivityRules.Event;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What has happened to one invoice, read from the records that already hold it. Nothing here writes. */
@Service
@RequiredArgsConstructor
public class InvoiceActivityService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Event> forInvoice(TenantId tenantId, UUID invoiceId) {
        UUID t = tenantId.getValue();
        List<List<Event>> rows = jdbc.query("""
                SELECT created_at, issued_at, paid_at, voided_at FROM invoices
                 WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL
                """, (rs, i) -> java.util.Arrays.asList(
                        InvoiceActivityRules.created(inst(rs.getTimestamp("created_at"))),
                        InvoiceActivityRules.issued(inst(rs.getTimestamp("issued_at"))),
                        InvoiceActivityRules.paidInFull(inst(rs.getTimestamp("paid_at"))),
                        InvoiceActivityRules.voided(inst(rs.getTimestamp("voided_at")))),
                invoiceId, t);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Invoice", invoiceId.toString());
        List<Event> own = rows.get(0);

        List<Event> emails = jdbc.query("""
                SELECT COALESCE(sent_at, created_at) AS at, status, to_email, subject, last_error FROM inv_email_outbox
                 WHERE tenant_id = ? AND doc_type = 'INVOICE' AND doc_id = ?
                """, (rs, i) -> InvoiceActivityRules.email(inst(rs.getTimestamp("at")), rs.getString("status"),
                        rs.getString("to_email"), rs.getString("subject"), rs.getString("last_error")), t, invoiceId);

        List<Event> payments = jdbc.query("""
                SELECT a.allocated_at AS at, a.amount, r.receipt_number, r.method, r.kind
                  FROM receipt_allocations a JOIN customer_receipts r ON r.id = a.receipt_id
                 WHERE a.tenant_id = ? AND a.invoice_id = ?
                """, (rs, i) -> "CREDIT_NOTE".equals(rs.getString("kind")) ? null
                        : InvoiceActivityRules.payment(inst(rs.getTimestamp("at")), rs.getBigDecimal("amount"),
                        rs.getString("receipt_number"), rs.getString("method")), t, invoiceId);

        List<Event> credits = jdbc.query("""
                SELECT COALESCE(issued_at, decided_at, created_at) AS at, status, credit_note_number, total, reason
                  FROM credit_notes WHERE tenant_id = ? AND invoice_id = ?
                """, (rs, i) -> InvoiceActivityRules.creditNote(inst(rs.getTimestamp("at")), rs.getString("status"),
                        rs.getString("credit_note_number"), rs.getBigDecimal("total"), rs.getString("reason")), t, invoiceId);

        List<Event> writeOffs = jdbc.query("""
                SELECT COALESCE(decided_at, requested_at) AS at, status, amount, reason
                  FROM invoice_write_offs WHERE tenant_id = ? AND invoice_id = ?
                """, (rs, i) -> InvoiceActivityRules.writeOff(inst(rs.getTimestamp("at")), rs.getString("status"),
                        rs.getBigDecimal("amount"), rs.getString("reason")), t, invoiceId);

        return InvoiceActivityRules.merge(own, emails, payments, credits, writeOffs);
    }

    private static Instant inst(Timestamp ts) { return ts == null ? null : ts.toInstant(); }
}
