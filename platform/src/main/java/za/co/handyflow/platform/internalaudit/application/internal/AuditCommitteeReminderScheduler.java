package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** Once a day, reminds committee members of a planned meeting that is three days away or less. Each meeting is reminded once (V1146). A failure is logged and tried again the next day. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditCommitteeReminderScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private record Due(UUID id, UUID tenantId, String title, LocalDate date, int reports) {}

    private final JdbcTemplate jdbc;
    private final AuditCommitteeNotifier notifier;

    @Scheduled(cron = "0 40 7 * * *", zone = "Africa/Johannesburg")
    public void daily() {
        SchedulerLease.run(lease, "internalaudit.AuditCommitteeReminderScheduler.daily", Duration.ofMinutes(60), this::dailyNow);
    }

    void dailyNow() {
        try { sweep(LocalDate.now(ZoneId.of("Africa/Johannesburg"))); } catch (Exception e) { log.error("[InternalAudit] Committee reminder sweep failed: {}", e.getMessage(), e); }
    }

    /** Returns how many meetings were reminded. */
    public int sweep(LocalDate today) {
        List<Due> due = jdbc.query("""
                SELECT m.id, m.tenant_id, m.title, m.meeting_date, (SELECT count(*) FROM audit_committee_pack_items p WHERE p.meeting_id = m.id)
                  FROM audit_committee_meetings m WHERE m.status = 'PLANNED' AND m.reminded_at IS NULL AND m.meeting_date BETWEEN ? AND ?""",
                (rs, i) -> new Due((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getInt(5)),
                today, today.plusDays(CommitteeRules.REMINDER_LEAD_DAYS));
        int done = 0;
        for (Due d : due) {
            if (!CommitteeRules.dueForReminder("PLANNED", false, d.date(), today)) continue;
            if (notifier.reminder(TenantId.of(d.tenantId()), d.id(), d.title(), d.date(), ChronoUnit.DAYS.between(today, d.date()), d.reports())) {
                jdbc.update("UPDATE audit_committee_meetings SET reminded_at = now() WHERE id = ? AND reminded_at IS NULL", d.id());
                done++;
            }
        }
        return done;
    }
}
