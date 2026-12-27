package za.co.handyflow.platform.tasks.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.tasks.domain.model.Task;
import za.co.handyflow.platform.tasks.domain.repository.TaskRepository;
import za.co.handyflow.platform.tasks.domain.rules.TasksDigestRules;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The two time-driven task notifications the gap analysis flagged as
 * missing — nothing "happens" to trigger either one, a clock does, same
 * division of responsibility as FleetNotificationScheduler /
 * CreativeNotificationScheduler: query, resolve a recipient, delegate to
 * NotificationService.send() for the actual dispatch.
 * <p>
 * Assignment and comment notifications are NOT here — those are
 * request-driven (something happens: a task gets assigned, a comment gets
 * posted) so they're fired directly from TasksService at the point of the
 * action, exactly like every other module's request-driven notifications.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TasksNotificationScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    /** Exact-day-match lead times: same idempotency style as Fleet's compliance alerts. */
    private static final int[] DUE_SOON_ALERT_DAYS = {3, 1};

    private final TaskRepository taskRepo;
    private final TasksService tasksService;
    private final NotificationService notificationService;

    // These sweeps are deliberately NOT wrapped in one transaction. Each notification send and each
    // alert-marker save commits on its own, so one bad task cannot abort the whole sweep, and cannot
    // roll back the markers of tasks already handled (which would make them alert again tomorrow).
    // "Today" is the business day (Task.today()), not the server's zone, so the sweeps agree with the
    // Africa/Johannesburg cron they run on even on a UTC host.
    //
    // NOT covered here: two application instances would both run these sweeps. That needs a
    // distributed lock (e.g. ShedLock), which is a dependency and infrastructure decision.

    //  Due-soon reminder: daily at 08:00 SAST

    @Scheduled(cron = "0 0 8 * * *", zone = "Africa/Johannesburg")
    public void checkDueSoon() {
        SchedulerLease.run(lease, "tasks.TasksNotificationScheduler.checkDueSoon", Duration.ofMinutes(60), this::checkDueSoonNow);
    }

    void checkDueSoonNow() {
        int sent = 0;
        int failed = 0;
        Set<UUID> digestTenants = tasksService.digestTenantIds();
        for (int leadDays : DUE_SOON_ALERT_DAYS) {
            LocalDate target = Task.today().plusDays(leadDays);
            List<Task> due = taskRepo.findDueOnDateAcrossTenants(target);
            for (Task task : due) {
                try {
                    // Companies on the daily digest hear about due-soon tasks there instead.
                    if (digestTenants.contains(task.getTenantId().getValue())) continue;
                    if (notifyDueSoon(task, leadDays)) sent++;
                } catch (Exception e) {
                    failed++;
                    log.warn("Due-soon notification failed for task={}: {}", task.getId(), e.toString());
                }
            }
        }
        log.info("Task due-soon sweep complete: notifications sent={} failed={}", sent, failed);
    }

    private boolean notifyDueSoon(Task task, int daysUntil) {
        Recipient recipient = tasksService.resolveRecipient(task.getTenantId(), task.getAssigneeId());
        if (recipient == null) return false;

        notificationService.send(NotificationRequest.builder()
                .tenantId(task.getTenantId())
                .type(NotificationType.TASK_DUE_SOON)
                .title("Task due in " + daysUntil + " day" + (daysUntil == 1 ? "" : "s") + ": " + task.getTitle())
                .message("\"" + task.getTitle() + "\" is due on " + task.getDueDate()
                        + " (" + daysUntil + " day" + (daysUntil == 1 ? "" : "s") + " from now).")
                .actionUrl("/tasks?board=" + task.getBoardId() + "&task=" + task.getId())
                .sourceModule("tasks")
                .sourceEntityId(task.getId().toString())
                .recipient(recipient)
                .build());
        return true;
    }

    //  Overdue alert: daily at 08:30 SAST, after the due-soon sweep

    @Scheduled(cron = "0 30 8 * * *", zone = "Africa/Johannesburg")
    public void checkOverdue() {
        SchedulerLease.run(lease, "tasks.TasksNotificationScheduler.checkOverdue", Duration.ofMinutes(60), this::checkOverdueNow);
    }

    void checkOverdueNow() {
        LocalDate today = Task.today();
        List<Task> overdue = taskRepo.findOverdueNeedingAlertAcrossTenants(today);
        int sent = 0;
        int failed = 0;
        Set<UUID> digestTenants = tasksService.digestTenantIds();

        for (Task task : overdue) {
            try {
                // Companies on the daily digest hear about overdue tasks there. The task is left unmarked, so turning the digest
                // off again brings the one-message-per-task alert back.
                if (digestTenants.contains(task.getTenantId().getValue())) continue;
                // Mark first, as Trip.markLongRunningAlertSent() does in Fleet: the idempotency guard is
                // set whether or not a recipient can be resolved, so a task with no resolvable recipient
                // is not re-checked (and re-logged as a failure) every single day.
                task.markOverdueAlertSent();
                taskRepo.save(task);

                Recipient recipient = tasksService.resolveRecipient(task.getTenantId(), task.getAssigneeId());
                if (recipient == null) continue;

                long daysOverdue = today.toEpochDay() - task.getDueDate().toEpochDay();
                notificationService.send(NotificationRequest.builder()
                        .tenantId(task.getTenantId())
                        .type(NotificationType.TASK_OVERDUE)
                        .title("Task overdue: " + task.getTitle())
                        .message("\"" + task.getTitle() + "\" was due on " + task.getDueDate()
                                + " and is now " + daysOverdue + " day" + (daysOverdue == 1 ? "" : "s") + " overdue.")
                        .actionUrl("/tasks?board=" + task.getBoardId() + "&task=" + task.getId())
                        .sourceModule("tasks")
                        .sourceEntityId(task.getId().toString())
                        .recipient(recipient)
                        .build());
                sent++;
            } catch (Exception e) {
                failed++;
                log.warn("Overdue alert failed for task={}: {}", task.getId(), e.toString());
            }
        }
        log.info("Task overdue sweep complete: flagged={} notifications sent={} failed={}", overdue.size(), sent, failed);
    }

    //  Daily digest: 08:00 SAST, only for companies that turned it on

    @Scheduled(cron = "0 0 8 * * *", zone = "Africa/Johannesburg")
    public void sendDailyDigests() {
        SchedulerLease.run(lease, "tasks.TasksNotificationScheduler.sendDailyDigests", Duration.ofMinutes(60), this::sendDailyDigestsNow);
    }

    void sendDailyDigestsNow() {
        LocalDate today = Task.today();
        int sent = 0;
        int failed = 0;
        for (UUID tenant : tasksService.digestTenantIds()) {
            try {
                for (Map.Entry<UUID, List<TasksDigestRules.Item>> e : tasksService.digestItems(tenant, today).entrySet()) {
                    try {
                        if (sendDigest(tenant, e.getKey(), e.getValue(), today)) sent++;
                    } catch (Exception ex) {
                        failed++;
                        log.warn("Task digest failed for tenant={} user={}: {}", tenant, e.getKey(), ex.toString());
                    }
                }
            } catch (Exception ex) {
                failed++;
                log.warn("Task digest failed for tenant={}: {}", tenant, ex.toString());
            }
        }
        log.info("Task digest sweep complete: digests sent={} failed={}", sent, failed);
    }

    private boolean sendDigest(UUID tenant, UUID userId, List<TasksDigestRules.Item> items, LocalDate today) {
        TasksDigestRules.Digest digest = TasksDigestRules.build(items, today);
        if (digest == null) return false;
        TenantId tenantId = TenantId.of(tenant);
        Recipient recipient = tasksService.resolveRecipient(tenantId, userId);
        if (recipient == null) return false;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.TASK_DIGEST)
                .title(digest.title())
                .message(digest.message())
                .actionUrl("/tasks")
                .sourceModule("tasks")
                .sourceEntityId(userId + ":" + today)
                .recipient(recipient)
                .build());
        return true;
    }
}
