package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.PrivacyRules;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Who looked at, or changed, a client's customer details (POPIA). Written in its own transaction so a read-only screen can still
 * leave a record, and so a problem with the log can never break the booking or the diary it was written for. The log is only ever
 * added to.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccessLogService {

    public static final String DIARY_VIEW = "DIARY_VIEW";
    public static final String LIST_VIEW = "LIST_VIEW";
    public static final String BOOKING_CREATED = "BOOKING_CREATED";
    public static final String BOOKING_MOVED = "BOOKING_MOVED";
    public static final String BOOKING_CANCELLED = "BOOKING_CANCELLED";
    public static final String BOOKING_COMPLETED = "BOOKING_COMPLETED";
    public static final String BOOKING_NO_SHOW = "BOOKING_NO_SHOW";
    public static final String PORTAL_DIARY_VIEW = "PORTAL_DIARY_VIEW";
    public static final String PORTAL_LIST_VIEW = "PORTAL_LIST_VIEW";
    public static final String PORTAL_BOOKING_APPROVED = "PORTAL_BOOKING_APPROVED";
    public static final String PORTAL_BOOKING_DECLINED = "PORTAL_BOOKING_DECLINED";
    public static final String BOOKING_CONFIRMED_FOR_CLIENT = "BOOKING_CONFIRMED_FOR_CLIENT";
    public static final String PORTAL_REPORT_VIEW = "PORTAL_REPORT_VIEW";
    public static final String CREDIT_NOTE_EMAILED = "CREDIT_NOTE_EMAILED";
    public static final String CREDIT_APPLIED = "CREDIT_APPLIED";
    public static final String PORTAL_CREDIT_NOTE_PDF = "PORTAL_CREDIT_NOTE_PDF";
    public static final String PORTAL_CHANGE_REQUESTED = "PORTAL_CHANGE_REQUESTED";
    public static final String CHANGE_REQUEST_DISMISSED = "CHANGE_REQUEST_DISMISSED";
    public static final String INTERACTION_LOGGED = "INTERACTION_LOGGED";
    public static final String INTERACTIONS_VIEW = "INTERACTIONS_VIEW";
    public static final String PORTAL_INTERACTIONS_VIEW = "PORTAL_INTERACTIONS_VIEW";
    public static final String MESSAGE_TAKEN = "MESSAGE_TAKEN";
    public static final String MESSAGE_CLOSED = "MESSAGE_CLOSED";
    public static final String MESSAGES_VIEW = "MESSAGES_VIEW";
    public static final String RULEBOOK_VIEW = "RULEBOOK_VIEW";
    public static final String RULEBOOK_SENT = "RULEBOOK_SENT";
    public static final String RULEBOOK_AGREED = "RULEBOOK_AGREED";
    public static final String PORTAL_RULEBOOK_VIEW = "PORTAL_RULEBOOK_VIEW";
    public static final String PORTAL_RULEBOOK_APPROVED = "PORTAL_RULEBOOK_APPROVED";
    public static final String PORTAL_RULEBOOK_CHANGES = "PORTAL_RULEBOOK_CHANGES";
    public static final String PORTAL_MESSAGE_READ = "PORTAL_MESSAGE_READ";
    public static final String PORTAL_MESSAGES_VIEW = "PORTAL_MESSAGES_VIEW";
    public static final String REMINDERS_VIEW = "REMINDERS_VIEW";
    public static final String CUSTOMER_CANCELLED = "CUSTOMER_CANCELLED";
    public static final String CUSTOMER_MOVED = "CUSTOMER_MOVED";
    public static final String PORTAL_INVITED = "PORTAL_INVITED";
    public static final String PORTAL_INVITE_RESENT = "PORTAL_INVITE_RESENT";
    public static final String PORTAL_REMOVED = "PORTAL_REMOVED";
    public static final String EXPORT = "EXPORT";
    public static final String REMOVED = "CUSTOMER_DATA_REMOVED";

    public record Entry(UUID id, UUID bookingId, UUID userId, String userName, String action, String detail, Instant at) {}

    private final JdbcTemplate jdbc;

    /** A screen of customer details was opened. Written at most once per person, client and screen in ten minutes. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void viewed(TenantId tenantId, UUID clientId, String action, String detail) {
        viewedBy(tenantId, clientId, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), action, detail);
    }

    /** Same, for someone who is not a staff user (a client's portal user). The name is kept as text so the log still reads after the account is gone. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void viewedBy(TenantId tenantId, UUID clientId, UUID userId, String userName, String action, String detail) {
        try {
            jdbc.update("""
                    INSERT INTO booka_access_log (tenant_id, client_id, user_id, user_name, action, detail)
                    SELECT ?, ?, ?, ?, ?, ?
                    WHERE NOT EXISTS (SELECT 1 FROM booka_access_log
                                      WHERE client_id = ? AND user_id IS NOT DISTINCT FROM ? AND action = ?
                                        AND at > now() - make_interval(mins => ?))
                    """, tenantId.getValue(), clientId, userId, userName, action, detail,
                    clientId, userId, action, (int) PrivacyRules.VIEW_LOG_WINDOW.toMinutes());
        } catch (RuntimeException e) {
            log.warn("Could not write the access log for client {}: {}", clientId, e.getMessage());
        }
    }

    /** Something was done to a booking, or the client's data was exported or removed. Always written. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void did(TenantId tenantId, UUID clientId, UUID bookingId, String action, String detail) {
        try {
            jdbc.update("INSERT INTO booka_access_log (tenant_id, client_id, booking_id, user_id, user_name, action, detail) VALUES (?,?,?,?,?,?,?)",
                    tenantId.getValue(), clientId, bookingId, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), action, detail);
        } catch (RuntimeException e) {
            log.warn("Could not write the access log for client {}: {}", clientId, e.getMessage());
        }
    }

    /** Same as {@link #did} for someone who is not a staff user (a client's portal user). Always written. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void didAs(TenantId tenantId, UUID clientId, UUID userId, String userName, String action, String detail) {
        try {
            jdbc.update("INSERT INTO booka_access_log (tenant_id, client_id, user_id, user_name, action, detail) VALUES (?,?,?,?,?,?)",
                    tenantId.getValue(), clientId, userId, userName, action, detail);
        } catch (RuntimeException e) {
            log.warn("Could not write the access log for client {}: {}", clientId, e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<Entry> recent(TenantId tenantId, UUID clientId, int limit, int offset) {
        return jdbc.query("""
                SELECT id, booking_id, user_id, user_name, action, detail, at FROM booka_access_log
                WHERE tenant_id = ? AND client_id = ? ORDER BY at DESC LIMIT ? OFFSET ?
                """, (rs, i) -> new Entry(rs.getObject("id", UUID.class), rs.getObject("booking_id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("user_name"), rs.getString("action"), rs.getString("detail"), rs.getTimestamp("at").toInstant()),
                tenantId.getValue(), clientId, Math.min(Math.max(limit, 1), 200), Math.max(offset, 0));
    }
}
