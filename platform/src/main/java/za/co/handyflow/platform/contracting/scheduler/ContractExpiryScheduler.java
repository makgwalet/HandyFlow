package za.co.handyflow.platform.contracting.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.contracting.application.internal.ContractEmails;
import za.co.handyflow.platform.contracting.domain.model.Contract;
import za.co.handyflow.platform.contracting.domain.model.ContractClock;
import za.co.handyflow.platform.contracting.domain.model.ContractNoticeRules;
import za.co.handyflow.platform.contracting.domain.model.RenewalReminderRules;
import za.co.handyflow.platform.contracting.domain.model.ContractParty;
import za.co.handyflow.platform.contracting.domain.repository.ContractPartyRepository;
import za.co.handyflow.platform.contracting.domain.model.ContractRenewalDecision;
import za.co.handyflow.platform.contracting.domain.repository.ContractRenewalDecisionRepository;
import za.co.handyflow.platform.contracting.domain.repository.ContractRepository;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Scheduled jobs for contract lifecycle management.
 *
 * *** THREE FIXES IN THIS VERSION — read all three before changing this
 * class again ***
 * <p>
 * 1. THE SILENT FAILURE: the previous version called {@code c.getParties()}
 * on Contract entities loaded directly from this scheduler's own repository
 * calls. {@code Contract.parties} is {@code @Transient} and starts empty on
 * every entity unless something explicitly calls {@code setParties(...)}
 * after a separate {@code ContractPartyRepository} query — see Contract's
 * Javadoc. Nothing here ever did that, so every renewal reminder email
 * silently iterated an empty list and sent nothing, while still logging
 * "Renewal reminder sent" right after — a false success signal. Fixed by
 * injecting {@link ContractPartyRepository} and calling
 * {@code setParties(partyRepo.findByContract(c.getId()))} before touching
 * {@code c.getParties()} anywhere.
 * <p>
 * 2. THE SCALABILITY BUG: {@code findAllTenantIds()} called
 * {@code contractRepo.findAll()} — loading every Contract row across every
 * tenant and status, full TEXT body column included, just to extract a
 * {@code Set<UUID>}. Replaced with
 * {@link ContractRepository#findDistinctActiveTenantIds()}, a genuine
 * single-column DISTINCT query.
 * <p>
 * 3. THE DEAD COLUMNS: V56 added reminder_30/14/7/1_sent_at specifically so
 * this scheduler could track which thresholds have already fired and catch
 * up if a day's run is missed — but the code used only an exact
 * {@code endDate = today+N} match with no persistence of what had already
 * been sent. That means a missed run permanently skips that contract's
 * reminder for that threshold — no way to catch up. Fixed by switching to a
 * range query ({@link ContractRepository#findSignedExpiringWithin}) plus
 * {@code Contract.isReminderSent()}/{@code markReminderSent()}, which
 * actually uses those columns and self-heals across missed runs.
 * <p>
 * KNOWN REMAINING GAP: "notify the owner" (the doc comment on the original
 * version's intent) isn't implemented — there's no user-lookup port
 * available to this module to resolve {@code Contract.createdBy} to an
 * email address, mirroring the same integration gap already solved for
 * Earthmoving/Fleet via {@code TenantAdminRecipients}. Until a dedicated
 * "resolve this specific user" lookup exists, reminders go out to contract
 * parties with a real email on file only. Worth revisiting once that lookup
 * exists rather than guessing at one here.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractExpiryScheduler {

    private final ContractRepository contractRepo;
    private final ContractPartyRepository partyRepo;
    private final ContractRenewalDecisionRepository decisionRepo;
    private final EmailService emailService;
    private final za.co.handyflow.platform.notifications.application.TenantAdminRecipients recipients;

    @org.springframework.beans.factory.annotation.Value("${contracting.signing.base-url:http://localhost:5173}")
    private String baseUrl;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.contracting.application.internal.ContractMailer mailer;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher events;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SchedulerLease lease;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.transaction.support.TransactionTemplate tx;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("d MMMM yyyy");

    @Scheduled(cron = "0 0 1 * * *", zone = "Africa/Johannesburg")
    public void scheduledExpiry() {
        SchedulerRuns.run(lease, tx, "contracting-expiry", java.time.Duration.ofMinutes(30), this::expireContracts);
    }

    public void expireContracts() {
        LocalDate today = ContractClock.today();
        log.info("[SCHEDULER] Checking for expired contracts on {}", today);

        List<UUID> tenantIds = contractRepo.findDistinctActiveTenantIds();
        int count = 0;

        for (UUID rawId : tenantIds) {
            TenantId tenantId = TenantId.of(rawId);
            List<Contract> expired = contractRepo.findExpired(tenantId, today);
            Set<UUID> decided = expired.isEmpty() ? Set.of()
                    : decisionRepo.findByContracts(rawId, expired.stream().map(Contract::getId).toList()).stream()
                            .map(ContractRenewalDecision::getContractId).collect(Collectors.toSet());
            for (Contract c : expired) {
                if (!shouldExpire(c, decided.contains(c.getId()))) {
                    log.info("[SCHEDULER] Contract={} tenant={} is past its end date but auto-renews; left signed until a renewal decision is recorded",
                            c.getContractNumber(), rawId);
                    continue;
                }
                try {
                    c.expire();
                    contractRepo.save(c);
                    if (events != null) events.publishEvent(za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.of(
                            c.getTenantId(), c.getId(), c.getContractNumber(),
                            za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.EXPIRED, null));
                    log.info("[SCHEDULER] Expired contract={} tenant={}", c.getContractNumber(), rawId);
                    count++;
                } catch (Exception e) {
                    log.error("[SCHEDULER] Failed to expire contract={}: {}",
                            c.getContractNumber(), e.getMessage());
                }
            }
        }
        log.info("[SCHEDULER] Expiry run complete — {} contracts expired", count);
    }

    /**
     * A signed contract past its end date expires, except an auto-renewing one with no renewal decision recorded. That one is neither
     * expired nor extended here: how and for how long it renews is set by its own terms, so a person records the decision (it shows
     * on the Renewals screen as past its end date).
     */
    static boolean shouldExpire(Contract c, boolean renewalDecisionRecorded) {
        return !c.isAutoRenew() || renewalDecisionRecorded;
    }

    /**
     * Renewal reminders — runs at 09:00 SAST daily. Range-based and
     * idempotency-tracked per threshold (see class Javadoc, fix #3) instead
     * of the previous exact-date match.
     */
    @Scheduled(cron = "0 0 9 * * *", zone = "Africa/Johannesburg")
    public void scheduledRenewalReminders() {
        SchedulerRuns.run(lease, tx, "contracting-renewal-reminders", java.time.Duration.ofMinutes(30), this::sendRenewalReminders);
    }

    public void sendRenewalReminders() {
        LocalDate today = ContractClock.today();
        LocalDate cutoff = today.plusDays(RenewalReminderRules.MAX_NOTICE_DAYS);
        log.info("[SCHEDULER] Checking renewal reminders for {}", today);

        List<UUID> tenantIds = contractRepo.findDistinctActiveTenantIds();
        int sent = 0;

        for (UUID rawId : tenantIds) {
            TenantId tenantId = TenantId.of(rawId);
            List<Contract> candidates = contractRepo.findSignedExpiringWithin(tenantId, today, cutoff);

            for (Contract c : candidates) {
                long daysUntil = ChronoUnit.DAYS.between(today, c.getEndDate());
                int notice = c.getRenewalNoticeDays();
                if (!RenewalReminderRules.due(daysUntil, notice, c::isReminderSent)) continue;
                if (sendRenewalReminderEmail(c, (int) daysUntil)) sent++;
                for (int marker : RenewalReminderRules.markersToSet(daysUntil, notice)) c.markReminderSent(marker);
                contractRepo.save(c);
            }
        }
        log.info("[SCHEDULER] Renewal reminder run complete — {} emails sent", sent);
    }

    /**
     * The reminder goes to the organisation's own people (the contract's creator, else the tenant's administrators), never to the
     * counterparties: they are not the ones who have to renew or end it. Returns true if at least one email was sent.
     */
    private boolean sendRenewalReminderEmail(Contract c, int daysLeft) {
        TenantId tenant = TenantId.of(c.getTenantId());
        var creator = c.getCreatedBy() == null ? java.util.List.<za.co.handyflow.platform.notifications.application.Recipient>of()
                : recipients.resolveUsers(tenant, java.util.List.of(c.getCreatedBy()));
        var to = ContractNoticeRules.pick(creator, () -> recipients.resolveTenantAdmins(tenant));

        String endDate = c.getEndDate() != null ? c.getEndDate().format(DATE_FMT) : "unknown";
        String subject = "Contract " + (c.isAutoRenew() ? "renews or ends" : "expires") + " in " + daysLeft + " day" + (daysLeft == 1 ? "" : "s")
                + ": " + c.getTitle();
        var content = ContractEmails.renewalReminder(c.getTitle(), c.getContractNumber(), daysLeft, endDate, c.isAutoRenew(), baseUrl);

        for (var r : to) {
            if (mailer != null) mailer.send(tenant, c.getId(), r.email(), subject, content, false, null, null);
            else emailService.send(r.email(), subject, za.co.handyflow.platform.shared.email.CustomerEmail.html(
                    new za.co.handyflow.platform.shared.email.CustomerEmail.Brand(null, null, null, "", null, ""), content));
        }
        if (to.isEmpty()) {
            log.warn("[SCHEDULER] Renewal reminder due for contract={} tenant={} in {}d but nobody in the organisation could be reached",
                    c.getContractNumber(), c.getTenantId(), daysLeft);
        } else {
            log.info("[SCHEDULER] Renewal reminder sent for contract={} expiresIn={}d recipients={}", c.getContractNumber(), daysLeft, to.size());
        }
        return !to.isEmpty();
    }
}
