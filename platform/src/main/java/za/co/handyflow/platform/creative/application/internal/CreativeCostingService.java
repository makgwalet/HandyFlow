package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreJobCost;
import za.co.handyflow.platform.creative.domain.model.CreTask;
import za.co.handyflow.platform.creative.domain.model.CreTimeEntry;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Time, other costs and approved freelancer cost of a job, and what they add up to against the budget and the quote. */
@Service
@RequiredArgsConstructor
public class CreativeCostingService {

    private final CreTimeEntryRepository timeRepo;
    private final CreJobCostRepository costRepo;
    private final CreTaskRepository taskRepo;
    private final CreJobRepository jobRepo;
    private final CreScopeChangeRepository scopeRepo;
    private final CreFreelancerEntryRepository freelancerRepo;
    private final AuditTrailFacade auditTrail;

    @Transactional(readOnly = true)
    public CostingResponse get(TenantId tenantId, UUID jobId) {
        return build(findJob(tenantId, jobId));
    }

    @Transactional
    public CostingResponse setDefaultRate(TenantId tenantId, UUID jobId, BigDecimal rate) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        job.setDefaultHourlyRate(rate);
        jobRepo.save(job);
        auditTrail.record(tenantId, "CREATIVE_JOB_RATE_SET", "CREATIVE_JOB", jobId, null, Map.of("rate", rate == null ? "NONE" : rate.toPlainString()));
        return build(job);
    }

    // ── Time ────────────────────────────────────────────────────────────────

    @Transactional
    public CostingResponse addTime(TenantId tenantId, UUID jobId, TimeEntryRequest req, UUID loggedBy) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        checkTask(jobId, req.taskId());
        CreTimeEntry e = CreTimeEntry.create(tenantId, jobId, req.taskId(), req.userId() != null ? req.userId() : loggedBy, req.workDate(),
                req.hours(), req.hourlyRate() != null ? req.hourlyRate() : job.getDefaultHourlyRate(), blankToNull(req.description()), loggedBy);
        e.setBillable(!Boolean.FALSE.equals(req.billable()));
        timeRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_TIME_LOGGED", "CREATIVE_JOB", jobId, null, Map.of("entryId", e.getId().toString(), "hours", e.getHours().toPlainString()));
        return build(job);
    }

    @Transactional
    public CostingResponse updateTime(TenantId tenantId, UUID jobId, UUID entryId, TimeEntryRequest req) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreTimeEntry e = timeRepo.findById(entryId).filter(x -> jobId.equals(x.getJobId())).orElseThrow(() -> new ResourceNotFoundException("Time entry", entryId.toString()));
        checkTask(jobId, req.taskId());
        // An edit that names no rate keeps the rate the entry already had; it does not fall back to today's default.
        e.update(req.taskId(), req.userId() != null ? req.userId() : e.getUserId(), req.workDate(), req.hours(),
                req.hourlyRate() != null ? req.hourlyRate() : e.getHourlyRate(), blankToNull(req.description()));
        if (req.billable() != null) e.setBillable(req.billable());
        timeRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_TIME_UPDATED", "CREATIVE_JOB", jobId, null, Map.of("entryId", entryId.toString(), "hours", e.getHours().toPlainString()));
        return build(job);
    }

    @Transactional
    public CostingResponse deleteTime(TenantId tenantId, UUID jobId, UUID entryId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreTimeEntry e = timeRepo.findById(entryId).filter(x -> jobId.equals(x.getJobId())).orElseThrow(() -> new ResourceNotFoundException("Time entry", entryId.toString()));
        timeRepo.delete(e);
        auditTrail.record(tenantId, "CREATIVE_TIME_DELETED", "CREATIVE_JOB", jobId, null, Map.of("entryId", entryId.toString()));
        return build(job);
    }

    // ── Other costs ─────────────────────────────────────────────────────────

    @Transactional
    public CostingResponse addCost(TenantId tenantId, UUID jobId, JobCostRequest req, UUID userId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreJobCost c = CreJobCost.create(tenantId, jobId, req.description().trim(), blankToNull(req.supplier()), req.amount(), req.costDate(), userId);
        costRepo.save(c);
        auditTrail.record(tenantId, "CREATIVE_COST_ADDED", "CREATIVE_JOB", jobId, null, Map.of("costId", c.getId().toString(), "amount", c.getAmount().toPlainString()));
        return build(job);
    }

    @Transactional
    public CostingResponse updateCost(TenantId tenantId, UUID jobId, UUID costId, JobCostRequest req) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreJobCost c = costRepo.findById(costId).filter(x -> jobId.equals(x.getJobId())).orElseThrow(() -> new ResourceNotFoundException("Cost", costId.toString()));
        c.update(req.description().trim(), blankToNull(req.supplier()), req.amount(), req.costDate());
        costRepo.save(c);
        auditTrail.record(tenantId, "CREATIVE_COST_UPDATED", "CREATIVE_JOB", jobId, null, Map.of("costId", costId.toString(), "amount", c.getAmount().toPlainString()));
        return build(job);
    }

    @Transactional
    public CostingResponse deleteCost(TenantId tenantId, UUID jobId, UUID costId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreJobCost c = costRepo.findById(costId).filter(x -> jobId.equals(x.getJobId())).orElseThrow(() -> new ResourceNotFoundException("Cost", costId.toString()));
        costRepo.delete(c);
        auditTrail.record(tenantId, "CREATIVE_COST_DELETED", "CREATIVE_JOB", jobId, null, Map.of("costId", costId.toString()));
        return build(job);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private CostingResponse build(CreJob job) {
        List<CreTimeEntry> time = timeRepo.findByJobIdOrderByWorkDateDescCreatedAtDesc(job.getId());
        List<CreJobCost> costs = costRepo.findByJobIdOrderByCostDateDescCreatedAtDesc(job.getId());
        BigDecimal estimated = taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(job.getId()).stream()
                .map(CreTask::getEstimatedHours).filter(h -> h != null).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal approvedScope = scopeRepo.findByJobIdOrderByCreatedAtDesc(job.getId()).stream()
                .filter(c -> "APPROVED".equals(c.getStatus())).map(c -> c.getExtraAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal freelancer = freelancerRepo.approvedCost(job.getTenantId(), job.getId());
        var s = CreCostingRules.summarise(CreScopeRules.revenue(job.getQuotedAmount(), approvedScope), job.getBudget(), estimated,
                time.stream().map(t -> new CreCostingRules.Entry(t.getHours(), t.getHourlyRate())).toList(),
                costs.stream().map(CreJobCost::getAmount).toList(), freelancer);
        BigDecimal billableHours = time.stream().filter(CreTimeEntry::isBillable).map(CreTimeEntry::getHours).reduce(BigDecimal.ZERO, BigDecimal::add);
        var summary = new CostingResponse.Summary(s.revenue(), s.budget(), s.loggedHours(), s.estimatedHours(), s.unratedHours(), s.timeCost(), s.otherCost(),
                s.totalCost(), s.margin(), s.marginPercent(), s.budgetUsedPercent(), s.remainingBudget(), s.overBudget(),
                s.freelancerCost(), billableHours, s.loggedHours().subtract(billableHours));
        var timeViews = time.stream().map(t -> new CostingResponse.TimeView(t.getId(), t.getTaskId(), t.getUserId(), t.getWorkDate(), t.getHours(), t.getHourlyRate(),
                t.getHourlyRate() == null ? null : t.getHours().multiply(t.getHourlyRate()).setScale(2, RoundingMode.HALF_UP), t.getDescription(), t.getCreatedAt(), t.isBillable())).toList();
        var costViews = costs.stream().map(c -> new CostingResponse.CostView(c.getId(), c.getDescription(), c.getSupplier(), c.getAmount(), c.getCostDate(), c.getCreatedAt())).toList();
        return new CostingResponse(job.getDefaultHourlyRate(), CreCostingRules.costingOpen(job.getStatus()), approvedScope, summary, timeViews, costViews, false);
    }

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private static CreJob requireOpen(CreJob job) {
        if (!CreCostingRules.costingOpen(job.getStatus())) {
            throw new HandyFlowException("Time and costs cannot be changed on a " + job.getStatus().toLowerCase() + " job.", HttpStatus.CONFLICT, "CREATIVE_COSTING_CLOSED");
        }
        return job;
    }

    private void checkTask(UUID jobId, UUID taskId) {
        if (taskId == null) return;
        taskRepo.findById(taskId).filter(t -> jobId.equals(t.getJobId())).orElseThrow(() -> new ResourceNotFoundException("Task", taskId.toString()));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
