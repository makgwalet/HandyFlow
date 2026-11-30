package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.RecurringEscalationRules;
import za.co.handyflow.platform.invoicing.domain.model.RecurringSchedule;
import za.co.handyflow.platform.invoicing.domain.repository.RecurringScheduleRepository;
import za.co.handyflow.platform.invoicing.dto.RecurringScheduleResponse;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Sets a schedule's yearly price increase, applies it when it falls due, and keeps the record of each increase. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecurringEscalationService {

    private final RecurringScheduleRepository scheduleRepo;
    private final RecurringScheduleService scheduleService;
    private final JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BusinessCalendar calendar;

    public record Applied(UUID scheduleId, String title, BigDecimal percent, BigDecimal totalBefore, BigDecimal totalAfter, LocalDate appliedOn, LocalDate nextOn) {}

    public record HistoryRow(LocalDate appliedOn, BigDecimal percent, BigDecimal totalBefore, BigDecimal totalAfter) {}

    /** Sets, changes or (both null) clears the increase. */
    @Transactional
    public RecurringScheduleResponse set(TenantId tenantId, UUID scheduleId, BigDecimal percent, LocalDate firstOn) {
        var schedule = scheduleRepo.findActiveById(tenantId, scheduleId).orElseThrow(() -> new ResourceNotFoundException("RecurringSchedule", scheduleId.toString()));
        String problem = RecurringEscalationRules.problem(percent, firstOn, BusinessCalendar.todayOf(calendar, tenantId), schedule.isVariableHours(), schedule.getStatus().name());
        if (problem != null) throw new IllegalArgumentException(problem);
        schedule.setEscalation(percent == null ? null : percent.setScale(2, java.math.RoundingMode.HALF_UP), firstOn);
        scheduleRepo.save(schedule);
        log.info("Yearly increase of schedule={} set to {}% from {}", scheduleId, percent, firstOn);
        return scheduleService.getSchedule(tenantId, scheduleId);
    }

    /**
     * Called by the scheduler for a schedule about to run, in the same transaction as the run. When the increase is due on that run's
     * day, every line's price goes up, the increase is recorded and the next one is a year on. Returns null when nothing was due.
     */
    @Transactional
    public Applied applyIfDue(RecurringSchedule schedule, LocalDate occurrenceDay) {
        if (schedule.getEscalationPercent() == null || schedule.isVariableHours()
                || !RecurringEscalationRules.due(schedule.getNextEscalationOn(), occurrenceDay)) return null;
        LocalDate due = schedule.getNextEscalationOn();
        BigDecimal percent = schedule.getEscalationPercent();
        // The unique (schedule, date) key stops a second node raising the same year twice; the loser's run fails and is retried.
        BigDecimal[] totals = schedule.applyEscalation(occurrenceDay);
        jdbc.update("INSERT INTO inv_recurring_escalations (id, tenant_id, schedule_id, applied_on, percent, total_before, total_after) VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID(), schedule.getTenantId().getValue(), schedule.getId(), due, percent, totals[0], totals[1]);
        scheduleRepo.save(schedule);
        log.info("Applied {}% yearly increase to schedule={} due={} total {} -> {}", percent, schedule.getId(), due, totals[0], totals[1]);
        return new Applied(schedule.getId(), schedule.getTitle(), percent, totals[0], totals[1], due, schedule.getNextEscalationOn());
    }

    @Transactional(readOnly = true)
    public List<HistoryRow> history(TenantId tenantId, UUID scheduleId) {
        return jdbc.query("SELECT applied_on, percent, total_before, total_after FROM inv_recurring_escalations WHERE tenant_id = ? AND schedule_id = ? ORDER BY applied_on DESC",
                (rs, i) -> new HistoryRow(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4)), tenantId.getValue(), scheduleId);
    }
}
