package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.*;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.TemplateRequest;
import za.co.handyflow.platform.creative.dto.TemplateResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reusable job plans. */
@Service
@RequiredArgsConstructor
public class CreativeTemplateService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final CreJobTemplateRepository templateRepo;
    private final CreTemplateItemRepository itemRepo;
    private final CreMilestoneRepository milestoneRepo;
    private final CreTaskRepository taskRepo;
    private final CreJobRepository jobRepo;
    private final AuditTrailFacade auditTrail;

    @Transactional(readOnly = true)
    public List<TemplateResponse> list(TenantId tenantId) {
        return templateRepo.findByTenantIdOrderByNameAsc(tenantId).stream()
                .map(t -> view(t, itemRepo.findByTemplateIdOrderBySortOrderAsc(t.getId()), false)).toList();
    }

    @Transactional(readOnly = true)
    public TemplateResponse get(TenantId tenantId, UUID id) {
        CreJobTemplate t = find(tenantId, id);
        return view(t, itemRepo.findByTemplateIdOrderBySortOrderAsc(id), true);
    }

    @Transactional
    public TemplateResponse create(TenantId tenantId, TemplateRequest req, UUID userId) {
        List<CreTemplateRules.Item> items = items(req);
        requireValid(items);
        if (templateRepo.countByTenantId(tenantId) >= CreTemplateRules.MAX_TEMPLATES) {
            throw new HandyFlowException("You can keep at most " + CreTemplateRules.MAX_TEMPLATES + " templates. Delete one you no longer use.", HttpStatus.CONFLICT, "CREATIVE_TEMPLATE_LIMIT");
        }
        CreJobTemplate t = templateRepo.save(CreJobTemplate.create(tenantId, req.name().trim(), blankToNull(req.jobType()), blankToNull(req.description()), userId));
        saveItems(tenantId, t.getId(), items);
        auditTrail.record(tenantId, "CREATIVE_TEMPLATE_CREATED", "CREATIVE_TEMPLATE", t.getId(), null, Map.of("name", t.getName(), "tasks", String.valueOf(items.size())));
        return get(tenantId, t.getId());
    }

    /** Saves a job's current plan as a template: its tasks, stages, estimates and the spacing of their due dates. */
    @Transactional
    public TemplateResponse fromJob(TenantId tenantId, UUID jobId, String name, UUID userId) {
        CreJob job = findJob(tenantId, jobId);
        List<CreMilestone> milestones = milestoneRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId);
        Map<UUID, String> stageOf = new java.util.HashMap<>();
        milestones.forEach(m -> stageOf.put(m.getId(), m.getTitle()));
        List<CreTemplateRules.PlanTask> plan = new ArrayList<>();
        for (CreTask t : taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId)) {
            plan.add(new CreTemplateRules.PlanTask(t.getMilestoneId() == null ? null : stageOf.get(t.getMilestoneId()), t.getTitle(), t.getEstimatedHours(), t.getDueDate()));
        }
        if (plan.isEmpty()) {
            throw new HandyFlowException("This job has no tasks to save. Add tasks to its plan first.", HttpStatus.BAD_REQUEST, "CREATIVE_TEMPLATE_EMPTY");
        }
        TemplateRequest req = new TemplateRequest(name, job.getJobType(), null,
                CreTemplateRules.fromPlan(plan).stream().map(i -> new TemplateRequest.Item(i.stage(), i.title(), i.estimatedHours(), i.dayOffset())).toList());
        return create(tenantId, req, userId);
    }

    @Transactional
    public TemplateResponse update(TenantId tenantId, UUID id, TemplateRequest req) {
        CreJobTemplate t = find(tenantId, id);
        List<CreTemplateRules.Item> items = items(req);
        requireValid(items);
        t.update(req.name().trim(), blankToNull(req.jobType()), blankToNull(req.description()));
        templateRepo.save(t);
        itemRepo.deleteByTemplateId(id);
        itemRepo.flush();
        saveItems(tenantId, id, items);
        auditTrail.record(tenantId, "CREATIVE_TEMPLATE_UPDATED", "CREATIVE_TEMPLATE", id, null, Map.of("name", t.getName(), "tasks", String.valueOf(items.size())));
        return get(tenantId, id);
    }

    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        CreJobTemplate t = find(tenantId, id);
        templateRepo.delete(t);
        auditTrail.record(tenantId, "CREATIVE_TEMPLATE_DELETED", "CREATIVE_TEMPLATE", id, Map.of("name", t.getName()), null);
    }

    /** Adds the template's stages and tasks to a job's plan, after what is already there. Jobs already delivered, invoiced or cancelled are refused. */
    @Transactional
    public int apply(TenantId tenantId, UUID id, UUID jobId, LocalDate startDate, UUID userId) {
        CreJobTemplate template = find(tenantId, id);
        CreJob job = findJob(tenantId, jobId);
        if (!CrePlanRules.planEditable(job.getStatus())) {
            throw new HandyFlowException("This job is closed, so its plan cannot be changed.", HttpStatus.CONFLICT, "CREATIVE_PLAN_CLOSED");
        }
        List<CreTemplateRules.Item> items = itemRepo.findByTemplateIdOrderBySortOrderAsc(id).stream()
                .map(i -> new CreTemplateRules.Item(i.getStage(), i.getTitle(), i.getEstimatedHours(), i.getDayOffset())).toList();
        CreTemplateRules.Applied applied = CreTemplateRules.apply(items, startDate != null ? startDate : LocalDate.now(SAST));

        int milestoneOrder = milestoneRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId).size();
        int taskOrder = taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(jobId).size();
        int created = 0;
        for (CreTemplateRules.Task t : applied.loose()) {
            taskRepo.save(CreTask.create(tenantId, jobId, null, t.title(), null, null, t.due(), t.estimatedHours(), taskOrder++, userId));
            created++;
        }
        for (CreTemplateRules.Stage s : applied.stages()) {
            CreMilestone m = milestoneRepo.save(CreMilestone.create(tenantId, jobId, s.title(), s.due(), milestoneOrder++, userId));
            for (CreTemplateRules.Task t : s.tasks()) {
                taskRepo.save(CreTask.create(tenantId, jobId, m.getId(), t.title(), null, null, t.due(), t.estimatedHours(), taskOrder++, userId));
                created++;
            }
        }
        auditTrail.record(tenantId, "CREATIVE_TEMPLATE_APPLIED", "CREATIVE_JOB", jobId, null, Map.of("template", template.getName(), "tasks", String.valueOf(created)));
        return created;
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private void saveItems(TenantId tenantId, UUID templateId, List<CreTemplateRules.Item> items) {
        int order = 0;
        for (CreTemplateRules.Item i : items) {
            itemRepo.save(CreTemplateItem.create(tenantId, templateId, blankToNull(i.stage()), i.title().trim(), i.estimatedHours(), i.dayOffset(), order++));
        }
    }

    private static List<CreTemplateRules.Item> items(TemplateRequest req) {
        if (req.items() == null) return List.of();
        return req.items().stream().map(i -> new CreTemplateRules.Item(i.stage(), i.title(), i.estimatedHours(), i.dayOffset())).toList();
    }

    private static void requireValid(List<CreTemplateRules.Item> items) {
        String problem = CreTemplateRules.problem(items);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CREATIVE_TEMPLATE_INVALID");
    }

    private static TemplateResponse view(CreJobTemplate t, List<CreTemplateItem> items, boolean withItems) {
        List<TemplateResponse.Item> views = withItems
                ? items.stream().map(i -> new TemplateResponse.Item(i.getStage(), i.getTitle(), i.getEstimatedHours(), i.getDayOffset())).toList() : List.of();
        return new TemplateResponse(t.getId(), t.getName(), t.getJobType(), t.getDescription(), items.size(), views);
    }

    private CreJobTemplate find(TenantId tenantId, UUID id) {
        return templateRepo.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Template", id.toString()));
    }

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
