package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.projects.application.internal.LabourCostRules.Assignment;
import za.co.handyflow.platform.projects.application.internal.LabourCostRules.Line;
import za.co.handyflow.platform.projects.application.internal.ProjectCostService.CostPosting;
import za.co.handyflow.platform.projects.domain.enums.CostEntryType;
import za.co.handyflow.platform.projects.domain.model.Project;
import za.co.handyflow.platform.projects.domain.model.TimeEntry;
import za.co.handyflow.platform.projects.domain.repository.ProjectBudgetLineRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectTimeEntryRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectResourceRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Puts approved time onto the project's cost ledger as labour cost, so actual cost, EAC and margin move when time is approved.
 * Safe to call twice for the same entry (the ledger key makes the second call return the first posting).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TimeCostPoster {

    public enum Outcome { POSTED, NO_RATE, NO_LABOUR_LINE, PROJECT_CLOSED }

    private final ProjectRepository           projectRepo;
    private final ProjectResourceRepository   resourceRepo;
    private final ProjectBudgetLineRepository lineRepo;
    private final ProjectCostService          costService;
    private final ProjectTimeEntryRepository  timeRepo;

    public Outcome postApproved(TenantId tenantId, TimeEntry t, UUID approverId) {
        Project project = projectRepo.findByTenantAndId(tenantId.getValue(), t.getProjectId()).orElse(null);
        if (project == null) return Outcome.PROJECT_CLOSED;
        if (!project.getStatus().isEditable()) {
            log.info("Approved time {} not costed: project {} is {}", t.getId(), project.getId(), project.getStatus());
            return Outcome.PROJECT_CLOSED;
        }
        List<Assignment> mine = resourceRepo.findByProject(project.getId()).stream()
                .filter(r -> "HUMAN".equals(r.getResourceType()) && t.getUserId().equals(r.getResourceId()))
                .map(r -> new Assignment(r.getTaskId(), r.getStartDate(), r.getEndDate(), r.getHourlyRate()))
                .toList();
        Optional<BigDecimal> rate = LabourCostRules.rate(mine, t.getTaskId(), t.getEntryDate());
        if (rate.isEmpty()) {
            log.info("Approved time {} not costed: {} has no hourly rate on project {}", t.getId(), t.getUserName(), project.getId());
            return Outcome.NO_RATE;
        }
        Optional<UUID> line = LabourCostRules.labourLine(lineRepo.findByProject(project.getId()).stream()
                .map(l -> new Line(l.getId(), l.getCategory(), l.getSortOrder())).toList());
        if (line.isEmpty()) {
            log.info("Approved time {} not costed: project {} has no LABOUR budget line", t.getId(), project.getId());
            return Outcome.NO_LABOUR_LINE;
        }
        BigDecimal amount = LabourCostRules.amount(t.getHours(), rate.get());
        costService.post(tenantId, project.getId(), new CostPosting(line.get(), CostEntryType.ACTUAL, amount,
                "TIME", t.getId().toString(),
                "Labour: " + t.getUserName() + ", " + t.getHours() + " h on " + t.getEntryDate(),
                t.getEntryDate(), LabourCostRules.idempotencyKey(t.getId()), approverId, null));
        return Outcome.POSTED;
    }

    /**
     * Costs the time that was approved before this existed (or while a rate or labour line was missing). Safe to run again: an entry
     * already costed is returned by the ledger key and counted as POSTED without posting twice.
     */
    public Map<Outcome, Integer> backfill(TenantId tenantId, UUID projectId, UUID actorId) {
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);
        for (TimeEntry t : timeRepo.findByProject(projectId)) {
            if (!"APPROVED".equals(t.getStatus())) continue;
            counts.merge(postApproved(tenantId, t, actorId), 1, Integer::sum);
        }
        return counts;
    }
}
