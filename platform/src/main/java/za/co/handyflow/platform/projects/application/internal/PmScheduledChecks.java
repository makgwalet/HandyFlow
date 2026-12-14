package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectRiskRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectTaskRepository;
import za.co.handyflow.platform.projects.domain.repository.SiteInductionRepository;
import za.co.handyflow.platform.projects.domain.repository.WorkPermitRepository;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Runs daily in SAST (Africa/Johannesburg) to detect and notify on:
 *  1. Overdue milestones  — planned_end < today and status != COMPLETED; mentioned at 1, 7, 14 and 30 days overdue only
 *  2. Red risk escalations — rating='RED' and updated_at in last 24 h
 *
 * Each job takes a {@link SchedulerLease}, so with several server instances only one of them sends.
 * Notification failures are swallowed by PmNotificationService (@Async + try-catch).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PmScheduledChecks {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final ProjectTaskRepository     taskRepo;
    private final ProjectRiskRepository     riskRepo;
    private final ProjectRepository         projectRepo;
    private final SiteInductionRepository  inductionRepo;
    private final WorkPermitRepository      permitRepo;
    private final PmNotificationService     notificationService;
    private final SchedulerLease            lease;

    // ── Overdue milestones — runs at 07:00 SAST every day ────────────────────

    @Scheduled(cron = "0 0 7 * * *", zone = "Africa/Johannesburg")
    @Transactional(readOnly = true)
    public void checkOverdueMilestones() {
        lease.runExclusively("pm-overdue-milestones", Duration.ofMinutes(10), this::overdueMilestones);
    }

    void overdueMilestones() {
        log.info("[PM] Running overdue milestone check");
        LocalDate today = LocalDate.now(SAST);

        taskRepo.findOverdueMilestones(today).forEach(row -> {
            try {
                LocalDate plannedEnd = LocalDate.parse(row[3].toString().substring(0, 10));
                if (!OverdueNoticeRules.shouldNotify(OverdueNoticeRules.daysOverdue(plannedEnd, today))) return;
                notificationService.notifyMilestoneOverdue(
                        (java.util.UUID) row[0],    // tenantId
                        (String) row[1],             // projectName
                        (String) row[2],             // milestoneTitle
                        plannedEnd.toString()        // plannedEnd
                );
            } catch (Exception e) {
                log.error("[PM] Error processing overdue milestone notification: {}", e.getMessage());
            }
        });
    }

    // ── Red risk escalations — runs at 08:00 SAST every day ─────────────────

    @Scheduled(cron = "0 0 8 * * *", zone = "Africa/Johannesburg")
    @Transactional
    public void checkRiskEscalations() {
        lease.runExclusively("pm-risk-escalations", Duration.ofMinutes(10), this::riskEscalations);
    }

    void riskEscalations() {
        log.info("[PM] Running risk escalation check");
        // Ratings that have fallen are remembered first, so a later rise counts as a new escalation.
        riskRepo.rememberLowerRatings();

        riskRepo.findDueEscalations().forEach(row -> {
            try {
                notificationService.notifyRiskEscalated(
                        (java.util.UUID) row[0],    // tenantId
                        (String) row[1],             // projectName
                        (String) row[2],             // riskTitle
                        (String) row[3]              // rating
                );
                riskRepo.markNotified((java.util.UUID) row[4]);   // only after the email was handed over
            } catch (Exception e) {
                log.error("[PM] Error processing risk escalation notification: {}", e.getMessage());
            }
        });
    }

    // ── Safety reminders — Mondays at 07:30 SAST ─────────────────────────────

    @Scheduled(cron = "0 30 7 * * MON", zone = "Africa/Johannesburg")
    @Transactional(readOnly = true)
    public void checkSafetyItems() {
        lease.runExclusively("pm-safety-reminders", Duration.ofMinutes(10), () -> safetyReminders(LocalDate.now(SAST)));
    }

    /** Inductions that run out within 7 days or ran out in the last 60, and permits still issued after they ended: one email per project. */
    void safetyReminders(LocalDate today) {
        if (!SafetyReminderRules.isSendDay(today)) return;
        log.info("[PM] Running safety reminder check");
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        inductionRepo.findRunningOut(today.minusDays(60), today.plusDays(7)).forEach(r -> {
            LocalDate until = LocalDate.parse(r[3].toString().substring(0, 10));
            rows.add(new String[]{r[0].toString(), (String) r[1], SafetyReminderRules.inductionLine((String) r[2], until, today)});
        });
        permitRepo.findOverdueToClose(today).forEach(r -> {
            LocalDate until = LocalDate.parse(r[5].toString().substring(0, 10));
            rows.add(new String[]{r[0].toString(), (String) r[1], SafetyReminderRules.permitLine(((Number) r[2]).intValue(), (String) r[4], until)});
        });
        SafetyReminderRules.group(rows).forEach((key, lines) -> {
            try {
                int bar = key.indexOf('|');
                notificationService.notifySafetyReminder(java.util.UUID.fromString(key.substring(0, bar)), key.substring(bar + 1), SafetyReminderRules.clip(lines));
            } catch (Exception e) {
                log.error("[PM] Error sending safety reminder: {}", e.getMessage());
            }
        });
    }

    // ── Client portal links running out — Mondays at 07:45 SAST ──────────────

    @Scheduled(cron = "0 45 7 * * MON", zone = "Africa/Johannesburg")
    @Transactional(readOnly = true)
    public void checkPortalLinks() {
        lease.runExclusively("pm-portal-link-reminders", Duration.ofMinutes(10), () -> portalLinkReminders(LocalDate.now(SAST)));
    }

    /** Links that run out within 14 days or ran out in the last 14: one email per company listing them. */
    void portalLinkReminders(LocalDate today) {
        if (!SafetyReminderRules.isSendDay(today)) return;
        log.info("[PM] Running portal link reminder check");
        java.time.Instant from = today.minusDays(PortalLinkRules.DAYS_BEHIND).atStartOfDay(SAST).toInstant();
        java.time.Instant to = today.plusDays(PortalLinkRules.DAYS_AHEAD + 1L).atStartOfDay(SAST).toInstant();
        java.util.Map<java.util.UUID, java.util.List<String>> byTenant = new java.util.LinkedHashMap<>();
        projectRepo.findPortalLinksRunningOut(from, to).forEach(r -> {
            LocalDate ends = toInstant(r[2]).atZone(SAST).toLocalDate();
            byTenant.computeIfAbsent((java.util.UUID) r[0], k -> new java.util.ArrayList<>()).add(PortalLinkRules.line((String) r[1], ends, today));
        });
        byTenant.forEach((tenant, lines) -> {
            try {
                notificationService.notifyPortalLinksRunningOut(tenant, SafetyReminderRules.clip(lines));
            } catch (Exception e) {
                log.error("[PM] Error sending portal link reminder: {}", e.getMessage());
            }
        });
    }

    /** A native query may hand back an Instant, a Timestamp or an OffsetDateTime depending on the driver. */
    private static java.time.Instant toInstant(Object o) {
        if (o instanceof java.time.Instant i) return i;
        if (o instanceof java.sql.Timestamp t) return t.toInstant();
        if (o instanceof java.time.OffsetDateTime d) return d.toInstant();
        throw new IllegalStateException("Unexpected date type " + o.getClass());
    }
}
