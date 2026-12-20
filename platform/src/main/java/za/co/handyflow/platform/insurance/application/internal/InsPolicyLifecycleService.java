package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.model.InsuranceRules;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The nightly steps, one policy per transaction. {@code InsNotificationScheduler} calls these from outside, so each call
 * gets its own transaction through the Spring proxy and one bad policy cannot undo the others.
 */
@Service
@RequiredArgsConstructor
public class InsPolicyLifecycleService {

    private final InsPolicyRepository policies;
    private final InsPolicyAudit audit;
    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;

    /** A scheduled policy whose start date has come goes live, and the term it renews is closed as RENEWED. */
    @Transactional
    public boolean activateOne(UUID id, LocalDate today) {
        InsPolicy p = policies.findById(id).orElse(null);
        if (p == null || !"SCHEDULED".equals(p.getStatus()) || p.getStartDate().isAfter(today)) return false;
        p.activate();
        policies.save(p);
        audit.record(p, "ACTIVATED", "Cover started (" + p.getStartDate() + ")", "SCHEDULED", "ACTIVE");
        UUID prevId = p.getRenewalOfPolicyId();
        if (prevId != null) {
            InsPolicy prev = policies.findById(prevId).orElse(null);
            if (prev != null && prev.isRenewable()) {
                String before = prev.getStatus();
                prev.markRenewed();
                policies.save(prev);
                audit.record(prev, "RENEWED", "Renewed by " + p.getPolicyNumber(), before, "RENEWED");
            }
        }
        return true;
    }

    /** Cover that ended before today and was not renewed is marked EXPIRED. */
    @Transactional
    public boolean expireOne(UUID id, LocalDate today) {
        InsPolicy p = policies.findById(id).orElse(null);
        if (p == null || !p.isRenewable() || !InsuranceRules.isExpired(p.getExpiryDate(), today)) return false;
        String before = p.getStatus();
        p.markExpired();
        policies.save(p);
        audit.record(p, "EXPIRED", "Cover ended on " + p.getExpiryDate() + " with no renewal recorded", before, "EXPIRED");
        notify(p, NotificationType.INSURANCE_POLICY_EXPIRED, "Insurance policy expired",
                "Policy " + p.getPolicyNumber() + " (" + p.getInsurerName() + ") ended on " + p.getExpiryDate() + " and was not renewed.");
        return true;
    }

    /**
     * One reminder for a whole company: every policy that has reached a new stage today (60/30/14/7/1 days before the end)
     * goes into a single notification, instead of one message per policy. All of the company's policies are marked in the
     * same transaction, so if sending fails nothing is marked and tomorrow's run tries again.
     * @return how many policies were in the reminder
     */
    @Transactional
    public int remindTenant(TenantId tenantId, List<UUID> policyIds, LocalDate today) {
        record Due(InsPolicy policy, int stage) {}
        List<Due> due = new java.util.ArrayList<>();
        for (UUID id : policyIds) {
            InsPolicy p = policies.findById(id).orElse(null);
            if (p == null || !p.isRenewable() || !tenantId.equals(p.getTenantId())) continue;
            Integer stage = InsuranceRules.reminderStageDue(p.getExpiryDate(), today, p.getReminderStage());
            if (stage != null) due.add(new Due(p, stage));
        }
        if (due.isEmpty()) return 0;
        due.sort(java.util.Comparator.comparing(d -> d.policy().getExpiryDate()));
        StringBuilder text = new StringBuilder();
        for (Due d : due) {
            InsPolicy p = d.policy();
            text.append("• ").append(p.getPolicyNumber()).append(" (").append(p.getInsurerName()).append(p.getAssetReference() == null || p.getAssetReference().isBlank() ? "" : ", " + p.getAssetReference())
                .append(") ends ").append(InsuranceRules.daysLeftText(p.getExpiryDate(), today)).append(" – ").append(p.getExpiryDate()).append('\n');
        }
        String title = due.size() == 1 ? "1 insurance policy ending soon" : due.size() + " insurance policies ending soon";
        List<Recipient> admins = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (!admins.isEmpty()) {
            notificationService.send(NotificationRequest.builder()
                    .tenantId(tenantId)
                    .type(NotificationType.INSURANCE_POLICY_EXPIRING)
                    .recipients(admins)
                    .title(title)
                    .message(text.toString().trim())
                    .actionUrl(due.size() == 1 ? "/insurance/policies/" + due.get(0).policy().getId() : "/insurance/overview")
                    .sourceModule("insurance")
                    .sourceEntityId(due.size() == 1 ? due.get(0).policy().getId().toString() : null)
                    .build());
        }
        for (Due d : due) { d.policy().markReminderSent(d.stage()); policies.save(d.policy()); }
        return due.size();
    }

    private void notify(InsPolicy policy, NotificationType type, String title, String message) {
        List<Recipient> admins = tenantAdminRecipients.resolveTenantAdmins(policy.getTenantId());
        if (admins.isEmpty()) return;
        notificationService.send(NotificationRequest.builder()
                .tenantId(policy.getTenantId())
                .type(type)
                .recipients(admins)
                .title(title)
                .message(message)
                .actionUrl("/insurance/policies/" + policy.getId())
                .sourceModule("insurance")
                .sourceEntityId(policy.getId().toString())
                .build());
    }
}
