package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.EmailBounceRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Addresses customer mail has bounced from. {@link #record} is the one entry point for a bounce, whether a person reports it
 * or a mail provider's callback does.
 */
@Service
@RequiredArgsConstructor
public class EmailBounceService {

    private final JdbcTemplate jdbc;

    public record Bounce(String email, String kind, String label, String reason, String source, Instant occurredAt) {}

    /** Notes that this address bounced and marks the latest email sent to it. Returns false when the address is not usable. */
    @Transactional
    public boolean record(TenantId tenantId, String email, String rawKind, String reason, String source, UUID reportedBy) {
        String addr = EmailBounceRules.normalise(email);
        if (addr == null) return false;
        String kind = EmailBounceRules.kindOf(rawKind);
        String why = EmailBounceRules.reason(reason);
        // A hard bounce is not softened by a later soft one.
        jdbc.update("""
                INSERT INTO inv_email_bounces (tenant_id, email_lower, kind, reason, source, reported_by) VALUES (?,?,?,?,?,?)
                ON CONFLICT (tenant_id, email_lower) DO UPDATE SET
                    kind = CASE WHEN inv_email_bounces.kind IN ('HARD','COMPLAINT') AND EXCLUDED.kind = 'SOFT' THEN inv_email_bounces.kind ELSE EXCLUDED.kind END,
                    reason = EXCLUDED.reason, source = EXCLUDED.source, occurred_at = NOW(), reported_by = EXCLUDED.reported_by
                """, tenantId.getValue(), addr, kind, why, "PROVIDER".equals(source) ? "PROVIDER" : "STAFF", reportedBy);
        jdbc.update("""
                UPDATE inv_email_outbox SET bounced_at = NOW(), bounce_reason = ?
                 WHERE id = (SELECT id FROM inv_email_outbox WHERE tenant_id = ? AND lower(to_email) = ? AND status = 'SENT'
                              ORDER BY sent_at DESC NULLS LAST LIMIT 1)
                """, why == null ? EmailBounceRules.label(kind) : why, tenantId.getValue(), addr);
        return true;
    }

    /** The address can be mailed again (it was fixed, or the report was a mistake). */
    @Transactional
    public void clear(TenantId tenantId, String email) {
        String addr = EmailBounceRules.normalise(email);
        if (addr == null) throw new HandyFlowException("That is not an email address", HttpStatus.BAD_REQUEST, "INVALID_EMAIL");
        jdbc.update("DELETE FROM inv_email_bounces WHERE tenant_id = ? AND email_lower = ?", tenantId.getValue(), addr);
    }

    @Transactional(readOnly = true)
    public boolean isBlocked(TenantId tenantId, String email) {
        String addr = EmailBounceRules.normalise(email);
        if (addr == null) return false;
        List<String> kinds = jdbc.queryForList("SELECT kind FROM inv_email_bounces WHERE tenant_id = ? AND email_lower = ?", String.class, tenantId.getValue(), addr);
        return !kinds.isEmpty() && EmailBounceRules.blocksSending(kinds.get(0));
    }

    @Transactional(readOnly = true)
    public List<Bounce> list(TenantId tenantId) {
        return jdbc.query("SELECT email_lower, kind, reason, source, occurred_at FROM inv_email_bounces WHERE tenant_id = ? ORDER BY occurred_at DESC LIMIT 200",
                (rs, i) -> new Bounce(rs.getString("email_lower"), rs.getString("kind"), EmailBounceRules.label(rs.getString("kind")), rs.getString("reason"),
                        rs.getString("source"), rs.getTimestamp("occurred_at").toInstant()), tenantId.getValue());
    }
}
