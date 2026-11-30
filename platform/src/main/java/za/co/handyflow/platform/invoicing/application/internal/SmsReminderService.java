package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.SmsService;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** SMS payment reminders: queued with the same send window as the email reminder, then sent by a sweep. A company must switch them on. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmsReminderService {

    private static final int BATCH = 50;

    private final JdbcTemplate jdbc;
    private final SmsService sms;

    @Value("${sms.enabled:false}")
    private boolean providerLive;

    public record View(boolean enabled, boolean providerLive) {}
    public record Item(UUID id, UUID invoiceId, String to, String body, String status, int attempts, String lastError, Instant createdAt, Instant sentAt) {}

    @Transactional(readOnly = true)
    public View view(TenantId tenantId) {
        return new View(enabled(tenantId), providerLive);
    }

    @Transactional(readOnly = true)
    public boolean enabled(TenantId tenantId) {
        List<Boolean> rows = jdbc.queryForList("SELECT enabled FROM inv_sms_settings WHERE tenant_id = ?", Boolean.class, tenantId.getValue());
        return !rows.isEmpty() && Boolean.TRUE.equals(rows.get(0));
    }

    @Transactional
    public View save(TenantId tenantId, boolean enabled) {
        jdbc.update("INSERT INTO inv_sms_settings (tenant_id, enabled, updated_at) VALUES (?,?,NOW()) ON CONFLICT (tenant_id) DO UPDATE SET enabled = EXCLUDED.enabled, updated_at = NOW()",
                tenantId.getValue(), enabled);
        return view(tenantId);
    }

    /**
     * Queues the reminder for one overdue invoice when the company has SMS on and the number is a mobile. Returns false when nothing was queued.
     * One SMS per invoice per ladder step is guaranteed by the caller, which only asks once per step.
     */
    @Transactional
    public boolean queue(TenantId tenantId, UUID invoiceId, UUID customerId, String company, String invoiceNumber, BigDecimal balance, long daysOverdue,
                         String phone, Instant notBefore) {
        if (!enabled(tenantId)) return false;
        String to = SmsReminderRules.toE164(phone);
        if (to == null) { log.info("SMS reminder for invoice {} not queued: no usable mobile number", invoiceNumber); return false; }
        jdbc.update("INSERT INTO inv_sms_outbox (id, tenant_id, invoice_id, customer_id, to_phone, body, next_attempt_at) VALUES (?,?,?,?,?,?,COALESCE(?::timestamptz, NOW()))",
                UUID.randomUUID(), tenantId.getValue(), invoiceId, customerId, to, SmsReminderRules.message(company, invoiceNumber, balance, daysOverdue),
                notBefore == null ? null : Timestamp.from(notBefore));
        return true;
    }

    /** Sends what is due. Rows are locked while worked on so two instances never text the same person twice. Returns how many were sent. */
    @Transactional
    public int processDue() {
        List<Object[]> due = jdbc.query("""
                SELECT id, to_phone, body, attempts FROM inv_sms_outbox
                WHERE status = 'PENDING' AND next_attempt_at <= NOW() ORDER BY next_attempt_at LIMIT ? FOR UPDATE SKIP LOCKED
                """, (rs, i) -> new Object[]{rs.getObject("id", UUID.class), rs.getString("to_phone"), rs.getString("body"), rs.getInt("attempts")}, BATCH);
        int sent = 0;
        for (Object[] row : due) {
            UUID id = (UUID) row[0];
            int attempts = (Integer) row[3] + 1;
            boolean ok = false;
            String error = null;
            try { ok = sms.send((String) row[1], (String) row[2]); if (!ok) error = "The SMS provider did not accept the message"; }
            catch (Exception e) { error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
            if (ok) {
                jdbc.update("UPDATE inv_sms_outbox SET status = 'SENT', attempts = ?, sent_at = NOW(), last_error = NULL WHERE id = ?", attempts, id);
                sent++;
            } else {
                String status = SmsReminderRules.statusAfter(attempts);
                jdbc.update("UPDATE inv_sms_outbox SET status = ?, attempts = ?, last_error = ?, next_attempt_at = NOW() + (? * interval '1 minute') WHERE id = ?",
                        status, attempts, error == null ? null : error.substring(0, Math.min(300, error.length())), SmsReminderRules.delayMinutes(attempts), id);
            }
        }
        return sent;
    }

    @Transactional(readOnly = true)
    public List<Item> recent(TenantId tenantId, int limit) {
        return jdbc.query("SELECT id, invoice_id, to_phone, body, status, attempts, last_error, created_at, sent_at FROM inv_sms_outbox WHERE tenant_id = ? ORDER BY created_at DESC LIMIT ?",
                (rs, i) -> new Item(rs.getObject("id", UUID.class), rs.getObject("invoice_id", UUID.class), rs.getString("to_phone"), rs.getString("body"), rs.getString("status"),
                        rs.getInt("attempts"), rs.getString("last_error"), rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("sent_at") == null ? null : rs.getTimestamp("sent_at").toInstant()),
                tenantId.getValue(), Math.max(1, Math.min(limit, 200)));
    }
}
