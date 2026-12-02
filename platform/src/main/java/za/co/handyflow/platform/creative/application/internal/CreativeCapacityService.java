package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.creative.domain.model.CreTask;
import za.co.handyflow.platform.creative.domain.repository.CreTaskRepository;
import za.co.handyflow.platform.creative.domain.repository.CreTimeEntryRepository;
import za.co.handyflow.platform.creative.dto.CapacityResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who has how much open work in the coming weeks. */
@Service
@RequiredArgsConstructor
public class CreativeCapacityService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    static final int TASK_LIMIT = 5000;
    static final int MAX_WEEKS = 8;
    static final BigDecimal MAX_HOURS_PER_WEEK = new BigDecimal("168");

    private final CreTaskRepository taskRepo;
    private final CreTimeEntryRepository timeRepo;

    @Transactional(readOnly = true)
    public CapacityResponse report(TenantId tenantId, Integer weeks, BigDecimal hoursPerWeek) {
        int n = weeks == null ? 4 : weeks;
        BigDecimal perWeek = hoursPerWeek == null ? CreCapacityRules.DEFAULT_HOURS_PER_WEEK : hoursPerWeek;
        if (n < 1 || n > MAX_WEEKS) {
            throw new HandyFlowException("Show between 1 and " + MAX_WEEKS + " weeks.", HttpStatus.BAD_REQUEST, "CREATIVE_CAPACITY_WEEKS");
        }
        if (perWeek.signum() <= 0 || perWeek.compareTo(MAX_HOURS_PER_WEEK) > 0) {
            throw new HandyFlowException("Hours per week must be more than 0 and at most 168.", HttpStatus.BAD_REQUEST, "CREATIVE_CAPACITY_HOURS");
        }
        LocalDate today = LocalDate.now(SAST);
        LocalDate first = CreCapacityRules.monday(today);

        List<CreTask> tasks = taskRepo.findOpenForCapacity(tenantId, PageRequest.of(0, TASK_LIMIT));
        List<CreCapacityRules.OpenTask> open = tasks.stream()
                .map(t -> new CreCapacityRules.OpenTask(t.getAssignedTo(), t.getDueDate(), t.getEstimatedHours())).toList();

        Map<UUID, BigDecimal> logged = new HashMap<>();
        for (Object[] r : timeRepo.hoursByUser(tenantId, first, first.plusWeeks(1))) {
            if (r[0] != null) logged.put((UUID) r[0], (BigDecimal) r[1]);
        }

        List<CapacityResponse.Row> rows = new ArrayList<>();
        for (CreCapacityRules.Load l : CreCapacityRules.loads(open, today, n, perWeek)) {
            rows.add(new CapacityResponse.Row(l.person(), l.weeks(), l.overdue(), l.later(), l.noDate(), l.openTasks(), l.withoutEstimate(), l.overloaded(),
                    l.person() == null ? null : logged.getOrDefault(l.person(), BigDecimal.ZERO)));
        }
        List<LocalDate> starts = new ArrayList<>();
        for (int i = 0; i < n; i++) starts.add(first.plusWeeks(i));
        return new CapacityResponse(starts, perWeek, tasks.size() >= TASK_LIMIT, rows);
    }
}
