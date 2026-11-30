package za.co.handyflow.platform.catalogue.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueNotificationRules;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueNotificationRules.Text;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Tells approvers that something waits for them, and tells the person who asked how it was decided. Each alert is an in-app
 * entry and an email, on the notification module's branded layout. A failure here is logged and never stops the approval itself.
 */
@Slf4j
@Component
public class CatalogueNotifier {

    static final int MAX_APPROVERS = 25;
    static final String PRICE_APPROVE = "CATALOGUE_PRICE_APPROVE";
    static final String ITEM_APPROVE = "CATALOGUE_APPROVE";
    static final String PRICE_WRITE = "CATALOGUE_PRICE_WRITE";
    private static final String URL = "/catalogue";

    private final NotificationService notificationService;
    private final TenantAdminRecipients recipients;

    public CatalogueNotifier(NotificationService notificationService, TenantAdminRecipients recipients) {
        this.notificationService = notificationService;
        this.recipients = recipients;
    }

    public void priceWaiting(TenantId tenantId, UUID itemId, UUID proposer, String itemName, String changeLine) {
        toApprovers(tenantId, PRICE_APPROVE, proposer, NotificationType.CATALOGUE_PRICE_PENDING, CatalogueNotificationRules.priceWaiting(itemName, changeLine), itemId);
    }

    public void priceDecided(TenantId tenantId, UUID itemId, UUID proposer, boolean approved, String itemName, String changeLine, String note, UUID decider) {
        toUser(tenantId, proposer, decider, NotificationType.CATALOGUE_PRICE_DECIDED, CatalogueNotificationRules.priceDecided(approved, itemName, changeLine, note), itemId);
    }

    public void itemWaiting(TenantId tenantId, UUID itemId, UUID requester, String itemName, String note) {
        toApprovers(tenantId, ITEM_APPROVE, requester, NotificationType.CATALOGUE_ITEM_PENDING, CatalogueNotificationRules.itemWaiting(itemName, note), itemId);
    }

    public void itemDecided(TenantId tenantId, UUID itemId, UUID requester, boolean approved, String itemName, String note, UUID decider) {
        toUser(tenantId, requester, decider, NotificationType.CATALOGUE_ITEM_DECIDED, CatalogueNotificationRules.itemDecided(approved, itemName, note), itemId);
    }

    /** The daily digest: scheduled prices that took effect, to the people who set prices (the company admins when nobody holds that permission). */
    public void pricesApplied(TenantId tenantId, List<String> lines) {
        if (lines == null || lines.isEmpty()) return;
        try {
            List<Recipient> found = recipients.resolveByPermission(tenantId, PRICE_WRITE, MAX_APPROVERS);
            if (found.isEmpty()) found = recipients.resolveTenantAdmins(tenantId);
            send(tenantId, NotificationType.CATALOGUE_PRICES_APPLIED, CatalogueNotificationRules.pricesApplied(lines), null, found);
        } catch (Exception e) {
            log.warn("Could not send the catalogue price digest tenant={}: {}", tenantId, e.getMessage());
        }
    }

    /** Tells the person who ran an import when rows were left out or failed. */
    public void importFinished(TenantId tenantId, UUID importer, String fileName, int created, int updated, int skipped, int failed) {
        if (!CatalogueNotificationRules.importNeedsAlert(skipped, failed)) return;
        toUser(tenantId, importer, null, NotificationType.CATALOGUE_IMPORT_DONE, CatalogueNotificationRules.importFinished(fileName, created, updated, skipped, failed), null);
    }

    private void toApprovers(TenantId tenantId, String permission, UUID actor, NotificationType type, Text text, UUID itemId) {
        try {
            List<Recipient> found = recipients.resolveByPermission(tenantId, permission, MAX_APPROVERS);
            if (found.isEmpty()) found = recipients.resolveTenantAdmins(tenantId);   // nobody holds the permission: the company's admins
            List<UUID> keep = CatalogueNotificationRules.without(found.stream().map(Recipient::userId).toList(), actor);
            send(tenantId, type, text, itemId, found.stream().filter(r -> r.userId() != null && keep.contains(r.userId())).toList());
        } catch (Exception e) {
            log.warn("Could not alert catalogue approvers tenant={}: {}", tenantId, e.getMessage());
        }
    }

    private void toUser(TenantId tenantId, UUID user, UUID decider, NotificationType type, Text text, UUID itemId) {
        try {
            if (user == null || user.equals(decider)) return;
            send(tenantId, type, text, itemId, recipients.resolveUsers(tenantId, List.of(user)));
        } catch (Exception e) {
            log.warn("Could not alert catalogue requester tenant={}: {}", tenantId, e.getMessage());
        }
    }

    private void send(TenantId tenantId, NotificationType type, Text text, UUID itemId, List<Recipient> to) {
        if (to.isEmpty()) { log.debug("No recipients for {} tenant={}", type, tenantId); return; }
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId).type(type).title(text.title()).message(text.message())
                .actionUrl(URL).sourceModule("catalogue").sourceEntityId(itemId == null ? null : itemId.toString())
                .recipients(to).build());
    }
}
