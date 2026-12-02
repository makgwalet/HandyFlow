package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativePlanService;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative/jobs/{jobId}")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "A job's work plan: milestones and tasks")
public class CreativePlanController {

    private final CreativePlanService plan;
    private final FeatureGuard featureGuard;

    @GetMapping("/plan")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "The job's milestones and tasks, with progress")
    public ResponseEntity<ApiResponse<PlanResponse>> get(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(plan.getPlan(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @PostMapping("/milestones")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<PlanResponse>> addMilestone(@PathVariable UUID jobId, @Valid @RequestBody MilestoneRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(plan.addMilestone(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/milestones/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<PlanResponse>> updateMilestone(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody MilestoneRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(plan.updateMilestone(TenantContext.getTenantIdAsObject(), jobId, id, req)));
    }

    @PostMapping("/milestones/{id}/complete")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Mark a milestone done; refused while any of its tasks is not done")
    public ResponseEntity<ApiResponse<PlanResponse>> completeMilestone(@PathVariable UUID jobId, @PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(plan.completeMilestone(TenantContext.getTenantIdAsObject(), jobId, id)));
    }

    @PostMapping("/milestones/{id}/reopen")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<PlanResponse>> reopenMilestone(@PathVariable UUID jobId, @PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(plan.reopenMilestone(TenantContext.getTenantIdAsObject(), jobId, id)));
    }

    @DeleteMapping("/milestones/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<PlanResponse>> deleteMilestone(@PathVariable UUID jobId, @PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(plan.deleteMilestone(TenantContext.getTenantIdAsObject(), jobId, id)));
    }

    @PostMapping("/tasks")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<PlanResponse>> addTask(@PathVariable UUID jobId, @Valid @RequestBody TaskRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(plan.addTask(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/tasks/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Replace a task's details; an empty field is cleared")
    public ResponseEntity<ApiResponse<PlanResponse>> updateTask(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody TaskRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(plan.updateTask(TenantContext.getTenantIdAsObject(), jobId, id, req)));
    }

    @PostMapping("/tasks/{id}/status")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<PlanResponse>> setTaskStatus(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody TaskStatusRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(plan.setTaskStatus(TenantContext.getTenantIdAsObject(), jobId, id, req.status())));
    }

    @DeleteMapping("/tasks/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<PlanResponse>> deleteTask(@PathVariable UUID jobId, @PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(plan.deleteTask(TenantContext.getTenantIdAsObject(), jobId, id)));
    }
}
