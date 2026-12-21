package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import za.co.handyflow.platform.complianceservices.domain.model.*;
import za.co.handyflow.platform.complianceservices.domain.repository.*;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.UserRecipientResolver;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * Tells people when contact happens. Always after the change is saved, and never able to undo it: a failure here is logged and nothing more.
 * Who is told on the practice's side: whoever has already replied on the thread; otherwise the people chosen for the daily digest.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ComplianceContactNotifier {

    private final NotificationService notifications;
    private final UserRecipientResolver resolver;
    private final ComplianceReminderRecipientRepository digestRecipients;
    private final CompliancePortalMessageRepository messages;
    private final PortalUserRepository portalUsers;
    private final CompliancePortalGrantRepository portalGrants;
    private final CsClientMailer mailer;

    @org.springframework.beans.factory.annotation.Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    public void clientWrote(TenantId tenantId, CompliancePortalQuery q, String clientName, boolean first) {
        later("client message", () -> {
            Set<UUID> people = new LinkedHashSet<>();
            for (CompliancePortalMessage m : messages.findForQuery(tenantId, q.getId())) {
                if ("STAFF".equals(m.getAuthorType()) && m.getAuthorId() != null) people.add(m.getAuthorId());
            }
            if (people.isEmpty()) for (ComplianceReminderRecipient r : digestRecipients.findForTenant(tenantId)) people.add(r.getUserId());
            tellStaff(tenantId, people, NotificationType.COMPLIANCESERVICES_CLIENT_MESSAGE, ContactNotices.clientWroteTitle(clientName, first),
                    ContactNotices.clientWroteMessage(clientName, q.getSubject(), first), "/complianceservices/requests", q.getId().toString());
        });
    }

    public void fileReceived(TenantId tenantId, ComplianceDocumentRequest r, String clientName) {
        later("client upload", () -> {
            Set<UUID> people = new LinkedHashSet<>();
            if (r.getRequestedBy() != null) people.add(r.getRequestedBy());
            else for (ComplianceReminderRecipient d : digestRecipients.findForTenant(tenantId)) people.add(d.getUserId());
            tellStaff(tenantId, people, NotificationType.COMPLIANCESERVICES_CLIENT_UPLOAD, ContactNotices.uploadTitle(clientName),
                    ContactNotices.uploadMessage(clientName, r.getTitle()), "/complianceservices/clients/" + r.getClientId() + "?tab=requests", r.getId().toString());
        });
    }

    /** The client who raised the query is told by email that there is a reply, without what it says. */
    public void practiceReplied(TenantId tenantId, CompliancePortalQuery q) {
        later("practice reply", () -> {
            var person = portalUsers.findById(q.getRaisedBy());
            if (person.isEmpty() || person.get().getEmail() == null) return;
            String practice = mailer.practiceName(tenantId);
            if (mailer.send(tenantId, person.get().getEmail(), CsClientEmails.repliedSubject(practice),
                    CsClientEmails.replied(practice, person.get().getFullName(), q.getSubject(), frontendUrl + "/compliance-services/portal/home"))) return;
            notifications.send(NotificationRequest.builder().tenantId(tenantId).type(NotificationType.COMPLIANCESERVICES_PRACTICE_REPLY)
                    .title(ContactNotices.replyTitle()).message(ContactNotices.replyMessage(q.getSubject())).sourceModule("complianceservices").sourceEntityId(q.getId().toString())
                    .recipients(List.of(Recipient.external(person.get().getFullName(), person.get().getEmail(), null))).build());
        });
    }

    /**
     * Tells the client's authorised representatives, by email, that a tender is waiting for their approval. Never able to undo the change that triggered it:
     * a failure is logged and nothing more. Nobody is told when no representative has been named (the tender page already says approval is outstanding).
     */
    public void tenderAwaitingApproval(TenantId tenantId, ClientTender tender) {
        later("tender approval", () -> {
            List<Recipient> to = new ArrayList<>();
            Set<UUID> seen = new HashSet<>();
            for (CompliancePortalGrant g : portalGrants.findForClient(tenantId, tender.getClientId())) {
                if (!"ACTIVE".equals(g.getStatus()) || !g.isAuthorisedRepresentative() || g.getPortalUserId() == null || !seen.add(g.getPortalUserId())) continue;
                portalUsers.findById(g.getPortalUserId()).filter(u -> u.getEmail() != null && !u.getEmail().isBlank())
                        .ifPresent(u -> to.add(Recipient.external(u.getFullName(), u.getEmail(), null)));
            }
            if (to.isEmpty()) return;
            String practice = mailer.practiceName(tenantId);
            List<Recipient> notQueued = new ArrayList<>();
            for (Recipient r : to) {
                if (!mailer.send(tenantId, r.email(), CsClientEmails.tenderSubject(practice),
                        CsClientEmails.tender(practice, r.displayName(), tender.getTenderNumber(), tender.getName(), frontendUrl + "/compliance-services/portal/home"))) notQueued.add(r);
            }
            if (notQueued.isEmpty()) return;
            notifications.send(NotificationRequest.builder().tenantId(tenantId).type(NotificationType.COMPLIANCESERVICES_TENDER_APPROVAL_DUE)
                    .title(ContactNotices.tenderApprovalTitle()).message(ContactNotices.tenderApprovalMessage(tender.getTenderNumber(), tender.getName()))
                    .sourceModule("complianceservices").sourceEntityId(tender.getId().toString()).recipients(notQueued).build());
        });
    }

    private void tellStaff(TenantId tenantId, Set<UUID> people, NotificationType type, String title, String message, String url, String entityId) {
        List<Recipient> to = new ArrayList<>();
        for (UUID id : people) resolver.resolveUser(tenantId, id).ifPresent(to::add);
        if (to.isEmpty()) return;
        notifications.send(NotificationRequest.builder().tenantId(tenantId).type(type).title(title).message(message).actionUrl(url)
                .sourceModule("complianceservices").sourceEntityId(entityId).recipients(to).build());
    }

    /** After the surrounding save commits, or straight away when there is no save in progress. */
    private void later(String what, Runnable work) {
        Runnable safe = () -> {
            try { work.run(); } catch (RuntimeException e) { log.warn("[ComplianceServices] could not hand over the {} notice: {}", what, e.getMessage()); }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { safe.run(); }
            });
        } else {
            safe.run();
        }
    }
}
