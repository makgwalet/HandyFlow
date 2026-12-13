package za.co.handyflow.platform.contracting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.contracting.domain.model.ContractEmailRules;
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
 * Contract emails that have been queued. {@link #enqueue} writes in its own transaction (it is called after the contract change has
 * committed). {@link #processDue} runs once a minute from {@link ContractEmailOutboxScheduler}: it sends what is due, tries again with a
 * growing wait, and gives up after five tries; those are shown on the contract, where a person can try them again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractEmailOutbox {

    private static final int BATCH = 20;

    public record Item(UUID id, String to, String subject, String status, int attempts, String lastError, Instant createdAt, Instant sentAt) {}

    private final JdbcTemplate jdbc;
    private final EmailService emailService;

    /** Queues an email. Returns false when there is no usable address (nothing is stored then). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean enqueue(TenantId tenantId, UUID contractId, Outgoing o) {
        if (!ContractEmailRules.deliverable(o.to())) {
            log.warn("Contract email not queued: no usable address (contract={})", contractId);
            return false;
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO contract_email_outbox (id, tenant_id, contract_id, to_email, subject, body_html, body_text, from_name, reply_to) VALUES (?,?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), contractId, o.to().trim(), ContractEmailRules.subject(o.subject()), o.html(), o.text(), o.fromName(), o.replyTo());
        int pos = 0;
        for (Attachment a : o.attachments()) addFile(id, pos++, false, null, a.name(), a.contentType(), a.content());
        for (InlineImage i : o.inline()) addFile(id, pos++, true, i.cid(), null, i.contentType(), i.content());
        return true;
    }

    private void addFile(UUID outboxId, int pos, boolean inline, String cid, String name, String type, byte[] content) {
        jdbc.update("INSERT INTO contract_email_outbox_files (id, outbox_id, position, inline_image, cid, name, content_type, content) VALUES (?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), outboxId, pos, inline, cid, name, type, content);
    }

    /** Sends what is due. Returns how many were sent. Rows are locked while worked on, so two instances never send the same email. */
    @Transactional
    public int processDue() {
        List<Object[]> due = jdbc.query("""
                SELECT id, to_email, subject, body_html, body_text, from_name, reply_to, attempts FROM contract_email_outbox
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
                jdbc.update("UPDATE contract_email_outbox SET status = 'SENT', attempts = ?, sent_at = NOW(), last_error = NULL, body_html = NULL, body_text = NULL WHERE id = ?", attempts, id);
                jdbc.update("DELETE FROM contract_email_outbox_files WHERE outbox_id = ?", id);
                sent++;
            } catch (Exception e) {
                String status = ContractEmailRules.statusAfter(attempts, false);
                jdbc.update("UPDATE contract_email_outbox SET status = ?, attempts = ?, last_error = ?, next_attempt_at = NOW() + (? * interval '1 minute') WHERE id = ?",
                        status, attempts, ContractEmailRules.errorText(e), ContractEmailRules.delayMinutes(attempts), id);
                if (ContractEmailRules.FAILED.equals(status)) log.error("Contract email {} given up on after {} attempts: {}", id, attempts, e.getMessage());
                else log.warn("Contract email {} failed (attempt {}): {}", id, attempts, e.getMessage());
            }
        }
        return sent;
    }

    private Outgoing outgoing(UUID id, Object[] row) {
        List<Attachment> files = new ArrayList<>();
        List<InlineImage> inline = new ArrayList<>();
        jdbc.query("SELECT inline_image, cid, name, content_type, content FROM contract_email_outbox_files WHERE outbox_id = ? ORDER BY position", rs -> {
            if (rs.getBoolean("inline_image")) inline.add(new InlineImage(rs.getString("cid"), rs.getBytes("content"), rs.getString("content_type")));
            else files.add(new Attachment(rs.getString("name"), rs.getBytes("content"), rs.getString("content_type")));
        }, id);
        return new Outgoing((String) row[1], (String) row[2], (String) row[3], (String) row[4], (String) row[5], (String) row[6], files, inline);
    }

    /** The emails about one contract, newest first. */
    @Transactional(readOnly = true)
    public List<Item> forContract(TenantId tenantId, UUID contractId) {
        return jdbc.query("SELECT id, to_email, subject, status, attempts, last_error, created_at, sent_at FROM contract_email_outbox "
                        + "WHERE tenant_id = ? AND contract_id = ? ORDER BY created_at DESC LIMIT 50",
                (rs, i) -> new Item(rs.getObject("id", UUID.class), rs.getString("to_email"), rs.getString("subject"), rs.getString("status"), rs.getInt("attempts"),
                        rs.getString("last_error"), rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("sent_at") == null ? null : rs.getTimestamp("sent_at").toInstant()),
                tenantId.getValue(), contractId);
    }

    /** Puts a given-up email back in the queue. It must belong to this contract. */
    @Transactional
    public void retry(TenantId tenantId, UUID contractId, UUID id) {
        List<String> status = jdbc.queryForList("SELECT status FROM contract_email_outbox WHERE id = ? AND tenant_id = ? AND contract_id = ?",
                String.class, id, tenantId.getValue(), contractId);
        if (status.isEmpty()) throw new ResourceNotFoundException("Email", id.toString());
        String problem = ContractEmailRules.retryProblem(status.get(0));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "NOT_FAILED");
        jdbc.update("UPDATE contract_email_outbox SET status = 'PENDING', attempts = 0, next_attempt_at = NOW(), last_error = NULL WHERE id = ?", id);
    }

    /** Old finished emails are not kept for ever: they hold a person's address and the subject we sent. */
    @Transactional
    public int purgeOld() {
        return jdbc.update("DELETE FROM contract_email_outbox WHERE status = 'SENT' AND created_at < NOW() - INTERVAL '180 days'");
    }
}
