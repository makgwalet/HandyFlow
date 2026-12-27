package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokPolicy;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokClient;
import za.co.handyflow.platform.insurancebrokerage.domain.repository.InsBrokClientRepository;
import za.co.handyflow.platform.insurancebrokerage.domain.repository.InsBrokPolicyRepository;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Daily sweep, same two-notification shape {@code InsNotificationScheduler}
 * (internal `insurance` module, Increment 8a) already uses: policies
 * expiring within 30 days (reminded at 30, 14 and 7 days via {@code
 * expiryReminderStage}), and policies past expiry with no renewal
 * (auto-marked EXPIRED). Follows {@code FacilityNotificationScheduler}/
 * {@code FmNotificationScheduler}'s own confirmed real
 * {@code NotificationService}/{@code NotificationRequest}/{@code
 * TenantAdminRecipients} call shape (builder-style request, recipients
 * resolved via {@code TenantAdminRecipients.resolveTenantAdmins()},
 * skip silently if no admins resolve) — NOT a guessed convenience method
 * (no {@code notifyTenantAdmins()} exists directly on
 * {@code NotificationService} itself).
 * <p>
 * CRON SLOT — UNCONFIRMED PLACEHOLDER, flagged not guessed: proposed at
 * <b>10:30 SAST</b>, immediately after {@code InsNotificationScheduler}'s
 * own proposed 10:15 SAST slot — kept in the same 15-minute-stagger
 * chain the rest of this engagement's schedulers follow, but that chain
 * has never been independently re-verified against a live checkout this
 * session either (same standing caveat carried in the handoff doc, §3
 * item 5). Confirm against the real {@code @Scheduled} cron values in
 * the checkout before relying on this not colliding with another
 * module's own sweep.
 * <p>
 * Requires two new {@code NotificationType} constants —
 * {@code INSURANCEBROKERAGE_POLICY_EXPIRING} and
 * {@code INSURANCEBROKERAGE_POLICY_EXPIRED} — see the accompanying
 * {@code InsuranceBrokerage-NotificationType-patch-instructions.md}.
 * Deliberately NOT reusing `insurance`'s own {@code
 * INSURANCE_POLICY_EXPIRING}/{@code INSURANCE_POLICY_EXPIRED} constants
 * — those two modules are independently subscribable (see package-info),
 * so their notification streams stay distinguishable too.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InsBrokNotificationScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final int EXPIRY_WARNING_DAYS = 30;

    private final InsBrokPolicyRepository policyRepository;
    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;
    private final InsBrokClientRepository clientRepository;
    private final JdbcTemplate jdbc;

    @Scheduled(cron = "0 30 10 * * *", zone = "Africa/Johannesburg") // 10:30 SAST daily — see class Javadoc re: placeholder status
    public void sweep() {
        SchedulerLease.runInTransaction(lease, "insurancebrokerage.InsBrokNotificationScheduler.sweep", Duration.ofMinutes(60), this::sweepNow);
    }

    void sweepNow() {
        log.info("[InsuranceBrokerage] Policy notification sweep starting");
        sendExpiringReminders();
        markPastExpiryAsExpired();
        log.info("[InsuranceBrokerage] Policy notification sweep complete");
    }

    private void sendExpiringReminders() {
        LocalDate today = LocalDate.now(SAST);
        LocalDate warningDate = today.plusDays(EXPIRY_WARNING_DAYS);

        List<InsBrokPolicy> expiring = policyRepository.findExpiringForReminder(today, warningDate);
        int sent = 0;
        for (InsBrokPolicy policy : expiring) {
            long daysLeft = ChronoUnit.DAYS.between(today, policy.getExpiryDate());
            Integer stage = InsBrokRules.dueReminderStage(daysLeft, policy.getExpiryReminderStage());
            if (stage == null) continue;
            try {
                notifyExpiring(policy, daysLeft);
                policy.markExpiryReminderSent(stage);
                policyRepository.save(policy);
                sent++;
            } catch (Exception e) {
                log.error("[InsuranceBrokerage] Failed to send expiry reminder for policy={}: {}",
                        policy.getId(), e.getMessage(), e);
            }
        }
        log.info("[InsuranceBrokerage] {} expiry reminder(s) sent", sent);
    }

    private void markPastExpiryAsExpired() {
        LocalDate today = LocalDate.now(SAST);
        List<InsBrokPolicy> pastExpiry = policyRepository.findPastExpiryNotRenewed(today);
        for (InsBrokPolicy policy : pastExpiry) {
            try {
                policy.markExpired();
                policyRepository.save(policy);
                notifyExpired(policy);
            } catch (Exception e) {
                log.error("[InsuranceBrokerage] Failed to auto-expire policy={}: {}",
                        policy.getId(), e.getMessage(), e);
            }
        }
        log.info("[InsuranceBrokerage] {} policy(ies) auto-marked EXPIRED", pastExpiry.size());
    }

    private void notifyExpiring(InsBrokPolicy policy, long daysLeft) {
        TenantId tenantId = TenantId.of(policy.getTenantId());
        InsBrokClient client = clientRepository.findActiveById(policy.getTenantId(), policy.getClientId()).orElse(null);
        List<Recipient> recipients = recipientsFor(tenantId, client);
        if (recipients.isEmpty()) return;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.INSURANCEBROKERAGE_POLICY_EXPIRING)
                .title("Client policy expires in " + daysLeft + (daysLeft == 1 ? " day: " : " days: ") + safeNumber(policy))
                .message("Policy " + safeNumber(policy) + " for " + clientLabel(client)
                        + " expires on " + policy.getExpiryDate() + ".")
                .actionUrl("/insurancebrokerage/policies/" + policy.getId())
                .sourceModule("insurancebrokerage")
                .sourceEntityId(policy.getId().toString())
                .recipients(recipients)
                .build());
    }

    private void notifyExpired(InsBrokPolicy policy) {
        TenantId tenantId = TenantId.of(policy.getTenantId());
        InsBrokClient client = clientRepository.findActiveById(policy.getTenantId(), policy.getClientId()).orElse(null);
        List<Recipient> recipients = recipientsFor(tenantId, client);
        if (recipients.isEmpty()) return;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.INSURANCEBROKERAGE_POLICY_EXPIRED)
                .title("Client policy EXPIRED unrenewed: " + safeNumber(policy))
                .message("Policy " + safeNumber(policy) + " for " + clientLabel(client)
                        + " expired on " + policy.getExpiryDate() + " with no renewal recorded.")
                .actionUrl("/insurancebrokerage/policies/" + policy.getId())
                .sourceModule("insurancebrokerage")
                .sourceEntityId(policy.getId().toString())
                .recipients(recipients)
                .build());
    }

    /** The company's admins plus the client's adviser, each once. A client with no adviser (or an adviser who is switched off) gets admins only. */
    private List<Recipient> recipientsFor(TenantId tenantId, InsBrokClient client) {
        java.util.Map<Object, Recipient> byUser = new java.util.LinkedHashMap<>();
        int anonymous = 0;
        for (Recipient r : tenantAdminRecipients.resolveTenantAdmins(tenantId)) {
            byUser.put(r.userId() != null ? r.userId() : "anon" + anonymous++, r);
        }
        if (client != null && client.getAdviserUserId() != null && !byUser.containsKey(client.getAdviserUserId())) {
            List<Recipient> adviser = jdbc.query(
                    "SELECT id, email, first_name, last_name, phone FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE' AND email IS NOT NULL",
                    (rs, n) -> Recipient.user(java.util.UUID.fromString(rs.getString("id")),
                            (rs.getString("first_name") + " " + rs.getString("last_name")).trim(), rs.getString("email"), rs.getString("phone")),
                    client.getAdviserUserId(), tenantId.getValue());
            adviser.forEach(r -> byUser.put(r.userId(), r));
        }
        return new java.util.ArrayList<>(byUser.values());
    }

    /** The client's name (never an id number or contact detail), or a plain word when it cannot be found. */
    private static String clientLabel(InsBrokClient client) {
        return client == null || client.getClientName() == null || client.getClientName().isBlank() ? "a client" : client.getClientName();
    }

    private String safeNumber(InsBrokPolicy policy) {
        return policy.getPolicyNumber() != null ? policy.getPolicyNumber() : policy.getId().toString();
    }
}
