package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The daily client reminder sweep. For each business that has turned client reminders ON, every open request that is due (see {@link BkReminderRules})
 * is gathered per client and one email per active portal user lists them. A request is marked reminded only once an email went out for it, so a client
 * with no active portal login is left alone and nothing is repeated. Nothing is sent for a business that has not turned it on.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BkClientReminderService {

    private final JdbcTemplate jdbc;
    private final NotificationService notificationService;
    private final AuditTrailFacade trail;

    private record Open(UUID id, UUID tenantId, UUID clientId, String question, Instant askedAt, Instant lastRemindedAt, int sent, int afterDays) {}
    private record Key(UUID tenantId, UUID clientId) {}

    /** Returns how many requests were reminded about. */
    public int sweep(Instant now) {
        List<Open> open = jdbc.query("""
                SELECT q.id, q.tenant_id, q.client_id, q.question, q.asked_at, q.last_reminded_at, q.reminders_sent, s.reminder_after_days
                  FROM bk_client_queries q JOIN bk_settings s ON s.tenant_id = q.tenant_id AND s.client_reminders = 'ON'
                 WHERE q.status = 'OPEN' AND q.reminders_sent < ?
                 ORDER BY q.asked_at""",
                (rs, n) -> new Open(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4),
                        rs.getTimestamp(5).toInstant(), rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(), rs.getInt(7), rs.getInt(8)),
                BkReminderRules.MAX_REMINDERS);
        Map<Key, List<Open>> byClient = new LinkedHashMap<>();
        for (Open o : open) {
            if (BkReminderRules.due("OPEN", o.askedAt(), o.lastRemindedAt(), o.sent(), now, o.afterDays())) {
                byClient.computeIfAbsent(new Key(o.tenantId(), o.clientId()), k -> new ArrayList<>()).add(o);
            }
        }
        int reminded = 0;
        for (Map.Entry<Key, List<Open>> e : byClient.entrySet()) {
            try {
                reminded += remind(e.getKey(), e.getValue());
            } catch (Exception ex) {
                log.error("[Bookkeeping] Client reminder failed for client={}: {}", e.getKey().clientId(), ex.getMessage(), ex);
            }
        }
        return reminded;
    }

    private int remind(Key key, List<Open> due) {
        List<String> emails = jdbc.queryForList("""
                SELECT DISTINCT invite_email FROM bk_portal_access_grants
                 WHERE tenant_id = ? AND client_id = ? AND status = 'ACTIVE' AND portal_user_id IS NOT NULL AND revoked_at IS NULL""",
                String.class, key.tenantId(), key.clientId());
        if (emails.isEmpty()) return 0;
        TenantId tenant = TenantId.of(key.tenantId());
        List<String> questions = due.stream().map(Open::question).toList();
        int sentTo = 0;
        for (String email : emails) {
            try {
                notificationService.send(NotificationRequest.builder()
                        .tenantId(tenant)
                        .type(NotificationType.BK_CLIENT_REQUEST_REMINDER)
                        .title(BkReminderRules.title(due.size()))
                        .message(BkReminderRules.message(questions))
                        .actionUrl("/bookkeeping/portal")
                        .sourceModule("bookkeeping")
                        .sourceEntityId(key.clientId().toString())
                        .recipient(Recipient.external(email, email, null))
                        .build());
                sentTo++;
            } catch (Exception ex) {
                log.error("[Bookkeeping] Could not send a client reminder to a portal user of client={}: {}", key.clientId(), ex.getMessage(), ex);
            }
        }
        if (sentTo == 0) return 0;
        for (Open o : due) {
            jdbc.update("UPDATE bk_client_queries SET reminders_sent = reminders_sent + 1, last_reminded_at = now() WHERE id = ? AND tenant_id = ? AND status = 'OPEN'",
                    o.id(), key.tenantId());
        }
        trail.record(tenant, "BK_CLIENT_REMINDER_SENT", "BK_CLIENT", key.clientId(), Map.of(),
                Map.of("requests", due.size(), "recipients", sentTo));
        return due.size();
    }
}
