package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Kind;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Text;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tells approvers that an audit request waits for them, and tells the person who asked how it was decided (in-app and email). A failure here is
 * logged and never stops the request or the decision itself.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditApprovalNotifier {
    static final int MAX_APPROVERS = 25;
    private static final String URL = "/internal-audit";

    private final NotificationService notifications;
    private final TenantAdminRecipients recipients;

    /** Approvers: for an extension, audit managers (audit administrators when it needs the head of audit); for the rest, plan approvers and administrators. */
    public void requested(TenantId tenant, Kind kind, UUID entityId, UUID actor, String subject, String reason, boolean headOfAudit) {
        try {
            List<String> permissions = kind == Kind.EXTENSION && !headOfAudit ? List.of("AUDIT_MANAGE", "AUDIT_ACTION_MANAGE", "AUDIT_ADMIN") : List.of("AUDIT_PLAN_APPROVE", "AUDIT_HEAD_APPROVE", "AUDIT_ADMIN");
            Map<UUID, Recipient> found = new LinkedHashMap<>();
            for (String p : permissions) for (Recipient r : recipients.resolveByPermission(tenant, p, MAX_APPROVERS)) if (r.userId() != null) found.putIfAbsent(r.userId(), r);
            if (found.isEmpty()) for (Recipient r : recipients.resolveTenantAdmins(tenant)) if (r.userId() != null) found.putIfAbsent(r.userId(), r);
            List<UUID> keep = AuditApprovalMessages.without(found.keySet(), actor);
            List<Recipient> to = new ArrayList<>();
            for (UUID id : keep) to.add(found.get(id));
            Text t = AuditApprovalMessages.requested(kind, subject, reason);
            send(tenant, NotificationType.AUDIT_APPROVAL_REQUESTED, t, entityId, to);
        } catch (Exception e) {
            log.warn("[InternalAudit] Could not alert approvers of a {} tenant={}: {}", kind, tenant.getValue(), e.getMessage());
        }
    }

    public void decided(TenantId tenant, Kind kind, UUID entityId, UUID requester, UUID decider, String subject, boolean approved, String note) {
        try {
            if (requester == null || requester.equals(decider)) return;
            send(tenant, NotificationType.AUDIT_APPROVAL_DECIDED, AuditApprovalMessages.decided(kind, subject, approved, note), entityId,
                    recipients.resolveUsers(tenant, List.of(requester)));
        } catch (Exception e) {
            log.warn("[InternalAudit] Could not tell the requester of a {} tenant={}: {}", kind, tenant.getValue(), e.getMessage());
        }
    }

    /** For the risk-acceptance expiry sweep: any notification to named users. */
    public void toUsers(TenantId tenant, NotificationType type, String title, String message, UUID entityId, List<UUID> userIds) {
        try { send(tenant, type, new Text(title, message), entityId, recipients.resolveUsers(tenant, userIds)); }
        catch (Exception e) { log.warn("[InternalAudit] Could not send {} tenant={}: {}", type, tenant.getValue(), e.getMessage()); }
    }

    public List<Recipient> admins(TenantId tenant) { return recipients.resolveTenantAdmins(tenant); }

    private void send(TenantId tenant, NotificationType type, Text text, UUID entityId, List<Recipient> to) {
        if (to == null || to.isEmpty()) { log.debug("No recipients for {} tenant={}", type, tenant.getValue()); return; }
        notifications.send(NotificationRequest.builder().tenantId(tenant).type(type).title(text.title()).message(text.message())
                .actionUrl(URL).sourceModule("internalaudit").sourceEntityId(entityId == null ? null : entityId.toString()).recipients(to).build());
    }
}
