package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Writes the inbox access log in its own transaction, so a refused or failed attempt is still on record even though the
 * operation around it rolled back.
 */
@Component
@RequiredArgsConstructor
class PlatformInboxLog {

    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID adminId, String adminEmail, UUID tenantId, UUID ticketId, String action, String reason,
                       String detail, String ip) {
        jdbc.update("INSERT INTO platform_inbox_access_log (id, admin_user_id, admin_email, tenant_id, ticket_id, action, reason, detail, ip_address, created_at) "
                        + "VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, ?, NOW())",
                adminId, adminEmail == null ? "unknown" : adminEmail, tenantId, ticketId, action, reason, cut(detail, 1000), ip);
    }

    private static String cut(String s, int max) {
        return s == null ? null : (s.length() > max ? s.substring(0, max) : s);
    }
}
