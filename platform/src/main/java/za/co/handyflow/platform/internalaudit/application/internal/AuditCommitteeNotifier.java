package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Text;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.*;

/** Tells committee members about meetings and packs, the head of audit about questions, and the asker about the answer. A failure is logged and never stops the action itself. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditCommitteeNotifier {
    static final int MAX_PEOPLE = 50;
    private static final String URL = "/internal-audit/committee-meetings";

    private final NotificationService notifications;
    private final TenantAdminRecipients recipients;

    public void scheduled(TenantId tenant, UUID meetingId, UUID actor, String title, LocalDate date) {
        toMembers(tenant, NotificationType.AUDIT_COMMITTEE_NOTICE, CommitteeMessages.scheduled(title, date), meetingId, actor);
    }

    public void packAdded(TenantId tenant, UUID meetingId, UUID actor, String meetingTitle, LocalDate date, String reportTitle) {
        toMembers(tenant, NotificationType.AUDIT_COMMITTEE_NOTICE, CommitteeMessages.packAdded(meetingTitle, date, reportTitle), meetingId, actor);
    }

    /** True when the reminder went out or there was nobody to tell; false when it failed and should be tried again. */
    public boolean reminder(TenantId tenant, UUID meetingId, String title, LocalDate date, long daysAway, int reports) {
        try {
            Map<UUID, Recipient> found = new LinkedHashMap<>();
            for (Recipient r : recipients.resolveByPermission(tenant, "AUDIT_COMMITTEE_READ", MAX_PEOPLE)) if (r.userId() != null) found.putIfAbsent(r.userId(), r);
            send(tenant, NotificationType.AUDIT_COMMITTEE_NOTICE, CommitteeMessages.reminder(title, date, daysAway, reports), meetingId, pick(found, null));
            return true;
        } catch (Exception e) {
            log.warn("[InternalAudit] Could not remind committee members tenant={}: {}", tenant.getValue(), e.getMessage());
            return false;
        }
    }

    public void questionRaised(TenantId tenant, UUID meetingId, UUID asker, String askerName, String reportTitle, String question) {
        try {
            Map<UUID, Recipient> found = new LinkedHashMap<>();
            for (String p : List.of("AUDIT_HEAD_APPROVE", "AUDIT_ADMIN")) for (Recipient r : recipients.resolveByPermission(tenant, p, MAX_PEOPLE)) if (r.userId() != null) found.putIfAbsent(r.userId(), r);
            send(tenant, NotificationType.AUDIT_COMMITTEE_QUESTION, CommitteeMessages.question(askerName, reportTitle, question), meetingId, pick(found, asker));
        } catch (Exception e) { log.warn("[InternalAudit] Could not alert the head of audit to a committee question tenant={}: {}", tenant.getValue(), e.getMessage()); }
    }

    public void answered(TenantId tenant, UUID meetingId, UUID asker, UUID answerer, String reportTitle, String answer) {
        try {
            if (asker == null || asker.equals(answerer)) return;
            send(tenant, NotificationType.AUDIT_COMMITTEE_QUESTION, CommitteeMessages.answered(reportTitle, answer), meetingId, recipients.resolveUsers(tenant, List.of(asker)));
        } catch (Exception e) { log.warn("[InternalAudit] Could not tell a committee member their question was answered tenant={}: {}", tenant.getValue(), e.getMessage()); }
    }

    private void toMembers(TenantId tenant, NotificationType type, Text text, UUID meetingId, UUID actor) {
        try {
            Map<UUID, Recipient> found = new LinkedHashMap<>();
            for (Recipient r : recipients.resolveByPermission(tenant, "AUDIT_COMMITTEE_READ", MAX_PEOPLE)) if (r.userId() != null) found.putIfAbsent(r.userId(), r);
            send(tenant, type, text, meetingId, pick(found, actor));
        } catch (Exception e) { log.warn("[InternalAudit] Could not alert committee members tenant={}: {}", tenant.getValue(), e.getMessage()); }
    }

    private static List<Recipient> pick(Map<UUID, Recipient> found, UUID actor) {
        List<Recipient> to = new ArrayList<>();
        for (UUID id : AuditApprovalMessages.without(found.keySet(), actor)) to.add(found.get(id));
        return to;
    }

    private void send(TenantId tenant, NotificationType type, Text text, UUID entityId, List<Recipient> to) {
        if (to == null || to.isEmpty()) { log.debug("No recipients for {} tenant={}", type, tenant.getValue()); return; }
        notifications.send(NotificationRequest.builder().tenantId(tenant).type(type).title(text.title()).message(text.message())
                .actionUrl(URL).sourceModule("internalaudit").sourceEntityId(entityId == null ? null : entityId.toString()).recipients(to).build());
    }
}
