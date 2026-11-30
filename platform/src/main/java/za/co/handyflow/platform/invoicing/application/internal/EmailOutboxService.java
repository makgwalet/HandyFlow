package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.EmailOutboxRules;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailService.Attachment;
import za.co.handyflow.platform.shared.EmailService.InlineImage;
import za.co.handyflow.platform.shared.EmailService.Outgoing;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Customer emails. {@link #enqueue} runs inside the caller's transaction, so an email exists only if the change that caused it was saved.
 * {@link #processDue} (once a minute, from {@link EmailOutboxScheduler}) sends them, retrying with a growing wait and giving up after five
 * tries; those given up on are shown on the document, where a person can try them again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailOutboxService {

    private static final int BATCH = 20;

    /** Which document an email is about, so its delivery can be shown on that document. */
    public record DocRef(String type, UUID id, String kind, Instant notBefore) {
        public DocRef(String type, UUID id, String kind) { this(type, id, kind, null); }
        public static final DocRef NONE = new DocRef(null, null, "EMAIL");
        /** The same document, with the email held back until this time (for example the start of business hours). */
        public DocRef notBefore(Instant t) { return new DocRef(type, id, kind, t); }
        public static DocRef invoice(UUID id, String kind) { return new DocRef("INVOICE", id, kind); }
        public static DocRef quote(UUID id, String kind) { return new DocRef("QUOTE", id, kind); }
        public static DocRef creditNote(UUID id, String kind) { return new DocRef("CREDIT_NOTE", id, kind); }
    }

    public record Item(UUID id, String kind, String to, String subject, String status, int attempts, String lastError, Instant createdAt, Instant sentAt,
                       Instant bouncedAt, String bounceReason) {}

    private final JdbcTemplate jdbc;
    private final EmailService emailService;

    /** Joins the caller's transaction. An address that cannot be used is dropped here, and the caller is told, rather than failing it. */
    @Transactional
    public boolean enqueue(TenantId tenantId, DocRef ref, Outgoing o) {
        if (!EmailOutboxRules.deliverable(o.to())) {
            log.warn("Email not queued: no usable address (doc={} {})", ref.type(), ref.id());
            return false;
        }
        if (blocked(tenantId, o.to())) {
            log.warn("Email not queued: this address bounced before (doc={} {})", ref.type(), ref.id());
            return false;
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO inv_email_outbox (id, tenant_id, doc_type, doc_id, kind, to_email, subject, body_html, body_text, from_name, reply_to, next_attempt_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,COALESCE(?::timestamptz, NOW()))",
                id, tenantId.getValue(), ref.type(), ref.id(), ref.kind() == null ? "EMAIL" : ref.kind(), o.to().trim(), EmailOutboxRules.subject(o.subject()),
                o.html(), o.text(), o.fromName(), o.replyTo(), ref.notBefore() == null ? null : java.sql.Timestamp.from(ref.notBefore()));
        int pos = 0;
        for (Attachment a : o.attachments()) addFile(id, pos++, false, null, a.name(), a.contentType(), a.content());
        for (InlineImage i : o.inline()) addFile(id, pos++, true, i.cid(), null, i.contentType(), i.content());
        return true;
    }

    /** An address that bounced for good (or whose owner complained) is not mailed automatically any more. */
    private boolean blocked(TenantId tenantId, String to) {
        String addr = za.co.handyflow.platform.invoicing.domain.model.EmailBounceRules.normalise(to);
        if (addr == null) return false;
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM inv_email_bounces WHERE tenant_id = ? AND email_lower = ? AND kind IN ('HARD','COMPLAINT')",
                Integer.class, tenantId.getValue(), addr);
        return n != null && n > 0;
    }

    private void addFile(UUID outboxId, int pos, boolean inline, String cid, String name, String type, byte[] content) {
        jdbc.update("INSERT INTO inv_email_outbox_files (id, outbox_id, position, inline_image, cid, name, content_type, content) VALUES (?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), outboxId, pos, inline, cid, name, type, content);
    }

    /** A history row for an email sent straight from a screen, where the person was told how it went. No content is kept. */
    @Transactional
    public void recordDirect(TenantId tenantId, DocRef ref, String to, String subject, Throwable failure) {
        jdbc.update("INSERT INTO inv_email_outbox (id, tenant_id, doc_type, doc_id, kind, to_email, subject, status, attempts, last_error, sent_at) VALUES (?,?,?,?,?,?,?,?,1,?,?)",
                UUID.randomUUID(), tenantId.getValue(), ref.type(), ref.id(), ref.kind() == null ? "EMAIL" : ref.kind(), to == null ? "" : to.trim(),
                EmailOutboxRules.subject(subject), failure == null ? EmailOutboxRules.SENT : EmailOutboxRules.ERROR, EmailOutboxRules.errorText(failure),
                failure == null ? java.sql.Timestamp.from(Instant.now()) : null);
    }

    /** Sends what is due. Returns how many were sent. Rows are locked while they are worked on, so two instances never send the same email. */
    @Transactional
    public int processDue() {
        List<Object[]> due = jdbc.query("""
                SELECT id, to_email, subject, body_html, body_text, from_name, reply_to, attempts FROM inv_email_outbox
                WHERE status = 'PENDING' AND next_attempt_at <= NOW()
                ORDER BY next_attempt_at LIMIT ? FOR UPDATE SKIP LOCKED
                """, (rs, i) -> new Object[]{rs.getObject("id", UUID.class), rs.getString("to_email"), rs.getString("subject"), rs.getString("body_html"),
                rs.getString("body_text"), rs.getString("from_name"), rs.getString("reply_to"), rs.getInt("attempts")}, BATCH);
        int sent = 0;
        for (Object[] row : due) {
            UUID id = (UUID) row[0];
            int attempts = (Integer) row[7] + 1;
            try {
                emailService.sendMessageNow(outgoing(id, row));
                jdbc.update("UPDATE inv_email_outbox SET status = 'SENT', attempts = ?, sent_at = NOW(), last_error = NULL, body_html = NULL, body_text = NULL WHERE id = ?", attempts, id);
                jdbc.update("DELETE FROM inv_email_outbox_files WHERE outbox_id = ?", id);
                sent++;
            } catch (Exception e) {
                String status = EmailOutboxRules.statusAfter(attempts, false);
                jdbc.update("UPDATE inv_email_outbox SET status = ?, attempts = ?, last_error = ?, next_attempt_at = NOW() + (? * interval '1 minute') WHERE id = ?",
                        status, attempts, EmailOutboxRules.errorText(e), EmailOutboxRules.delayMinutes(attempts), id);
                if (EmailOutboxRules.FAILED.equals(status)) log.error("Customer email {} given up on after {} attempts: {}", id, attempts, e.getMessage());
                else log.warn("Customer email {} failed (attempt {}): {}", id, attempts, e.getMessage());
            }
        }
        return sent;
    }

    private Outgoing outgoing(UUID id, Object[] row) {
        List<Attachment> files = new ArrayList<>();
        List<InlineImage> inline = new ArrayList<>();
        jdbc.query("SELECT inline_image, cid, name, content_type, content FROM inv_email_outbox_files WHERE outbox_id = ? ORDER BY position", rs -> {
            if (rs.getBoolean("inline_image")) inline.add(new InlineImage(rs.getString("cid"), rs.getBytes("content"), rs.getString("content_type")));
            else files.add(new Attachment(rs.getString("name"), rs.getBytes("content"), rs.getString("content_type")));
        }, id);
        return new Outgoing((String) row[1], (String) row[2], (String) row[3], (String) row[4], (String) row[5], (String) row[6], files, inline);
    }

    /** The emails about one document, newest first. */
    @Transactional(readOnly = true)
    public List<Item> forDocument(TenantId tenantId, String docType, UUID docId) {
        return jdbc.query("SELECT id, kind, to_email, subject, status, attempts, last_error, created_at, sent_at, bounced_at, bounce_reason FROM inv_email_outbox "
                        + "WHERE tenant_id = ? AND doc_type = ? AND doc_id = ? ORDER BY created_at DESC LIMIT 50",
                (rs, i) -> new Item(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("to_email"), rs.getString("subject"), rs.getString("status"),
                        rs.getInt("attempts"), rs.getString("last_error"), rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("sent_at") == null ? null : rs.getTimestamp("sent_at").toInstant(),
                        rs.getTimestamp("bounced_at") == null ? null : rs.getTimestamp("bounced_at").toInstant(), rs.getString("bounce_reason")),
                tenantId.getValue(), docType, docId);
    }

    @Transactional
    public void retry(TenantId tenantId, UUID id) {
        List<String> status = jdbc.queryForList("SELECT status FROM inv_email_outbox WHERE id = ? AND tenant_id = ?", String.class, id, tenantId.getValue());
        if (status.isEmpty()) throw new ResourceNotFoundException("Email", id.toString());
        String problem = EmailOutboxRules.retryProblem(status.get(0));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "NOT_FAILED");
        jdbc.update("UPDATE inv_email_outbox SET status = 'PENDING', attempts = 0, next_attempt_at = NOW(), last_error = NULL WHERE id = ?", id);
    }

    /** Old finished emails are not kept for ever: they hold a customer's address and the subject we sent. */
    @Transactional
    public int purgeOld() {
        return jdbc.update("DELETE FROM inv_email_outbox WHERE status IN ('SENT','ERROR') AND created_at < NOW() - INTERVAL '180 days'");
    }
}
