package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreMilestone;
import za.co.handyflow.platform.creative.domain.model.CreTask;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreMilestoneRepository;
import za.co.handyflow.platform.creative.domain.repository.CreTaskRepository;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A job's work plan: milestones and the tasks under them. The plan can only be changed while the job is live. */
@Service
@RequiredArgsConstructor
public class CreativePlanService {

    private final CreMilestoneRepository milestoneRepo;
    private final CreTaskRepository taskRepo;
    private final CreJobRepository jobRepo;
    private final AuditTrailFacade auditTrail;

    @Transactional(readOnly = true)
    public PlanResponse getPlan(TenantId tenantId, UUID jobId) {
        CreJob job = findJob(tenantId, jobId);
        List<CreMilestone> milestones = milestoneRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId);
        List<CreTask> tasks = taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId);
        int done = (int) tasks.stream().filter(CreTask::isDone).count();
        var views = milestones.stream().map(m -> new PlanResponse.MilestoneView(m.getId(), m.getTitle(), m.getDueDate(), m.getStatus(), m.getCompletedAt(),
                tasks.stream().filter(t -> m.getId().equals(t.getMilestoneId())).map(CreativePlanService::view).toList())).toList();
        var loose = tasks.stream().filter(t -> t.getMilestoneId() == null).map(CreativePlanService::view).toList();
        return new PlanResponse(tasks.size(), done, CrePlanRules.progressPercent(done, tasks.size()), CrePlanRules.planEditable(job.getStatus()), views, loose);
    }

    // ── Milestones ──────────────────────────────────────────────────────────

    @Transactional
    public PlanResponse addMilestone(TenantId tenantId, UUID jobId, MilestoneRequest req, UUID userId) {
        requireEditable(findJob(tenantId, jobId));
        int next = milestoneRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId).size();
        CreMilestone m = CreMilestone.create(tenantId, jobId, req.title().trim(), req.dueDate(), next, userId);
        milestoneRepo.save(m);
        auditTrail.record(tenantId, "CREATIVE_MILESTONE_CREATED", "CREATIVE_JOB", jobId, null, Map.of("milestoneId", m.getId().toString(), "title", m.getTitle()));
        return getPlan(tenantId, jobId);
    }

    @Transactional
    public PlanResponse updateMilestone(TenantId tenantId, UUID jobId, UUID milestoneId, MilestoneRequest req) {
        requireEditable(findJob(tenantId, jobId));
        CreMilestone m = findMilestone(jobId, milestoneId);
        m.update(req.title().trim(), req.dueDate());
        milestoneRepo.save(m);
        return getPlan(tenantId, jobId);
    }

    @Transactional
    public PlanResponse completeMilestone(TenantId tenantId, UUID jobId, UUID milestoneId) {
        requireEditable(findJob(tenantId, jobId));
        CreMilestone m = findMilestone(jobId, milestoneId);
        int open = (int) taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId).stream()
                .filter(t -> milestoneId.equals(t.getMilestoneId()) && !t.isDone()).count();
        if (!CrePlanRules.canCompleteMilestone(open)) {
            throw conflict(open + " task(s) under this milestone are not done yet.");
        }
        m.complete();
        milestoneRepo.save(m);
        auditTrail.record(tenantId, "CREATIVE_MILESTONE_COMPLETED", "CREATIVE_JOB", jobId, null, Map.of("milestoneId", milestoneId.toString()));
        return getPlan(tenantId, jobId);
    }

    @Transactional
    public PlanResponse reopenMilestone(TenantId tenantId, UUID jobId, UUID milestoneId) {
        requireEditable(findJob(tenantId, jobId));
        CreMilestone m = findMilestone(jobId, milestoneId);
        m.reopen();
        milestoneRepo.save(m);
        return getPlan(tenantId, jobId);
    }

    @Transactional
    public PlanResponse deleteMilestone(TenantId tenantId, UUID jobId, UUID milestoneId) {
        requireEditable(findJob(tenantId, jobId));
        CreMilestone m = findMilestone(jobId, milestoneId);
        boolean hasTasks = taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId).stream().anyMatch(t -> milestoneId.equals(t.getMilestoneId()));
        if (hasTasks) throw conflict("Move or delete this milestone's tasks first.");
        milestoneRepo.delete(m);
        auditTrail.record(tenantId, "CREATIVE_MILESTONE_DELETED", "CREATIVE_JOB", jobId, null, Map.of("milestoneId", milestoneId.toString()));
        return getPlan(tenantId, jobId);
    }

    // ── Tasks ───────────────────────────────────────────────────────────────

    @Transactional
    public PlanResponse addTask(TenantId tenantId, UUID jobId, TaskRequest req, UUID userId) {
        requireEditable(findJob(tenantId, jobId));
        checkMilestone(jobId, req.milestoneId());
        int next = taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId).size();
        CreTask t = CreTask.create(tenantId, jobId, req.milestoneId(), req.title().trim(), blankToNull(req.description()), req.assignedTo(),
                req.dueDate(), req.estimatedHours(), next, userId);
        taskRepo.save(t);
        auditTrail.record(tenantId, "CREATIVE_TASK_CREATED", "CREATIVE_JOB", jobId, null, Map.of("taskId", t.getId().toString(), "title", t.getTitle()));
        return getPlan(tenantId, jobId);
    }

    @Transactional
    public PlanResponse updateTask(TenantId tenantId, UUID jobId, UUID taskId, TaskRequest req) {
        requireEditable(findJob(tenantId, jobId));
        CreTask t = findTask(jobId, taskId);
        checkMilestone(jobId, req.milestoneId());
        t.update(req.milestoneId(), req.title().trim(), blankToNull(req.description()), req.assignedTo(), req.dueDate(), req.estimatedHours());
        taskRepo.save(t);
        return getPlan(tenantId, jobId);
    }

    @Transactional
    public PlanResponse setTaskStatus(TenantId tenantId, UUID jobId, UUID taskId, String status) {
        requireEditable(findJob(tenantId, jobId));
        if (!CrePlanRules.TASK_STATUSES.contains(status)) {
            throw new HandyFlowException("Unknown task status: " + status, HttpStatus.BAD_REQUEST, "CREATIVE_BAD_TASK_STATUS");
        }
        CreTask t = findTask(jobId, taskId);
        if (t.isDone() && !"DONE".equals(status) && t.getMilestoneId() != null
                && milestoneRepo.findById(t.getMilestoneId()).map(CreMilestone::isDone).orElse(false)) {
            throw conflict("Reopen the milestone before reopening one of its tasks.");
        }
        if (!t.getStatus().equals(status)) {
            String before = t.getStatus();
            t.setStatus(status);
            taskRepo.save(t);
            auditTrail.record(tenantId, "CREATIVE_TASK_STATUS_CHANGED", "CREATIVE_JOB", jobId, Map.of("status", before), Map.of("taskId", taskId.toString(), "status", status));
        }
        return getPlan(tenantId, jobId);
    }

    @Transactional
    public PlanResponse deleteTask(TenantId tenantId, UUID jobId, UUID taskId) {
        requireEditable(findJob(tenantId, jobId));
        CreTask t = findTask(jobId, taskId);
        taskRepo.delete(t);
        auditTrail.record(tenantId, "CREATIVE_TASK_DELETED", "CREATIVE_JOB", jobId, null, Map.of("taskId", taskId.toString()));
        return getPlan(tenantId, jobId);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private CreMilestone findMilestone(UUID jobId, UUID id) {
        return milestoneRepo.findById(id).filter(m -> jobId.equals(m.getJobId())).orElseThrow(() -> new ResourceNotFoundException("Milestone", id.toString()));
    }

    private CreTask findTask(UUID jobId, UUID id) {
        return taskRepo.findById(id).filter(t -> jobId.equals(t.getJobId())).orElseThrow(() -> new ResourceNotFoundException("Task", id.toString()));
    }

    /** A task's milestone must be one of this job's, and not already done. */
    private void checkMilestone(UUID jobId, UUID milestoneId) {
        if (milestoneId == null) return;
        CreMilestone m = findMilestone(jobId, milestoneId);
        if (m.isDone()) throw conflict("That milestone is done. Reopen it to add or move tasks into it.");
    }

    private static void requireEditable(CreJob job) {
        if (!CrePlanRules.planEditable(job.getStatus())) {
            throw conflict("The plan of a " + job.getStatus().toLowerCase() + " job cannot be changed.");
        }
    }

    private static HandyFlowException conflict(String message) {
        return new HandyFlowException(message, HttpStatus.CONFLICT, "CREATIVE_PLAN_CONFLICT");
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static PlanResponse.TaskView view(CreTask t) {
        return new PlanResponse.TaskView(t.getId(), t.getMilestoneId(), t.getTitle(), t.getDescription(), t.getStatus(), t.getAssignedTo(),
                t.getDueDate(), t.getEstimatedHours(), t.getCompletedAt());
    }
}
