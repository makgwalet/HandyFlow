package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeTemplateService;
import za.co.handyflow.platform.creative.dto.ApplyTemplateRequest;
import za.co.handyflow.platform.creative.dto.SaveTemplateRequest;
import za.co.handyflow.platform.creative.dto.TemplateRequest;
import za.co.handyflow.platform.creative.dto.TemplateResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative/templates")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Reusable job plans")
public class CreativeTemplateController {

    private final CreativeTemplateService templates;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    public ResponseEntity<ApiResponse<List<TemplateResponse>>> list() {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(templates.list(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    public ResponseEntity<ApiResponse<TemplateResponse>> get(@PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(templates.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<TemplateResponse>> create(@Valid @RequestBody TemplateRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(templates.create(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/from-job/{jobId}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Save a job's plan (stages, tasks, estimates, spacing of due dates) as a template")
    public ResponseEntity<ApiResponse<TemplateResponse>> fromJob(@PathVariable UUID jobId, @Valid @RequestBody SaveTemplateRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(templates.fromJob(TenantContext.getTenantIdAsObject(), jobId, req.name(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<TemplateResponse>> update(@PathVariable UUID id, @Valid @RequestBody TemplateRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(templates.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        featureGuard.requireModule("creative");
        templates.delete(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/apply")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Add the template's stages and tasks to a job's plan; due dates are the start date plus each task's day offset")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> apply(@PathVariable UUID id, @Valid @RequestBody ApplyTemplateRequest req) {
        featureGuard.requireModule("creative");
        int n = templates.apply(TenantContext.getTenantIdAsObject(), id, req.jobId(), req.startDate(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(Map.of("tasksAdded", n)));
    }
}
