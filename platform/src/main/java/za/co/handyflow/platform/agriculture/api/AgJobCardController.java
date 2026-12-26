package za.co.handyflow.platform.agriculture.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.agriculture.application.internal.AgJobCardService;
import za.co.handyflow.platform.agriculture.application.internal.AgJobCardService.Caller;
import za.co.handyflow.platform.agriculture.dto.JobCardRequests;
import za.co.handyflow.platform.agriculture.dto.JobCardResponse;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Job cards: farm work given to a worker, with a checklist, hours and photos, handed in and approved by a supervisor.
 * A supervisor holds AGRICULTURE_TASK_MANAGE; a worker holds AGRICULTURE_TASK_EXECUTE and sees only the cards given to them.
 * Both also need AGRICULTURE_READ to open the screens. Which farms a person may use is decided by the farm-access guard from the URL.
 * See docs/agriculture/AGRICULTURE-JOB-CARDS-2026-12-26.md.
 */
@RestController
@RequestMapping("/api/v1/agriculture")
@RequiredArgsConstructor
@Tag(name = "Agriculture - Job cards", description = "Farm work given to workers, with checklist, hours, photos and approval")
public class AgJobCardController {

    private static final String SOURCE_MODULE = "agriculture";
    private static final String MANAGE = "AGRICULTURE_TASK_MANAGE";

    private final AgJobCardService service;
    private final EvidenceFacade evidenceFacade;
    private final FeatureGuard featureGuard;

    private static Caller caller() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean manager = auth != null && auth.getAuthorities().stream().anyMatch(a -> MANAGE.equals(a.getAuthority()));
        return new Caller(TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), manager);
    }

    private TenantId tenant() {
        featureGuard.requireModule(SOURCE_MODULE);
        return TenantContext.getTenantIdAsObject();
    }

    // ── lists and one card ───────────────────────────────────────────────

    @GetMapping("/farms/{farmId}/job-cards")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    @Operation(summary = "Job cards of a farm (a worker sees only their own)")
    public ResponseEntity<ApiResponse<Page<JobCardResponse>>> listForFarm(
            @PathVariable UUID farmId, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean mine, @PageableDefault(size = 50) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(service.list(tenant(), caller(), farmId, status, mine, pageable)));
    }

    @GetMapping("/job-cards")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    @Operation(summary = "Job cards across the farms you may use (a worker sees only their own)")
    public ResponseEntity<ApiResponse<Page<JobCardResponse>>> list(
            @RequestParam(required = false) UUID farmId, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean mine, @PageableDefault(size = 50) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(service.list(tenant(), caller(), farmId, status, mine, pageable)));
    }

    @GetMapping("/job-cards/{id}")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.get(tenant(), caller(), id)));
    }

    // ── supervisor ───────────────────────────────────────────────────────

    @PostMapping("/farms/{farmId}/job-cards")
    @PreAuthorize("hasAuthority('AGRICULTURE_TASK_MANAGE')")
    @Operation(summary = "Create a job card on a farm, optionally giving it to someone")
    public ResponseEntity<ApiResponse<JobCardResponse>> create(@PathVariable UUID farmId, @Valid @RequestBody JobCardRequests.Create request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Job card created",
                service.create(tenant(), caller(), farmId, request)));
    }

    @PutMapping("/job-cards/{id}")
    @PreAuthorize("hasAuthority('AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> update(@PathVariable UUID id, @Valid @RequestBody JobCardRequests.Update request) {
        return ResponseEntity.ok(ApiResponse.success("Job card updated", service.update(tenant(), caller(), id, request)));
    }

    @PostMapping("/job-cards/{id}/assign")
    @PreAuthorize("hasAuthority('AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> assign(@PathVariable UUID id, @Valid @RequestBody JobCardRequests.Assign request) {
        return ResponseEntity.ok(ApiResponse.success("Job card assigned", service.assign(tenant(), caller(), id, request.userId())));
    }

    @PostMapping("/job-cards/{id}/approve")
    @PreAuthorize("hasAuthority('AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> approve(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Job card approved", service.approve(tenant(), caller(), id)));
    }

    @PostMapping("/job-cards/{id}/send-back")
    @PreAuthorize("hasAuthority('AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> sendBack(@PathVariable UUID id, @Valid @RequestBody JobCardRequests.Reason request) {
        return ResponseEntity.ok(ApiResponse.success("Job card sent back", service.sendBack(tenant(), caller(), id, request.reason())));
    }

    @PostMapping("/job-cards/{id}/cancel")
    @PreAuthorize("hasAuthority('AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> cancel(@PathVariable UUID id, @Valid @RequestBody JobCardRequests.Reason request) {
        return ResponseEntity.ok(ApiResponse.success("Job card cancelled", service.cancel(tenant(), caller(), id, request.reason())));
    }

    @PostMapping("/job-cards/{id}/checklist")
    @PreAuthorize("hasAuthority('AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> addItem(@PathVariable UUID id, @Valid @RequestBody JobCardRequests.AddItem request) {
        return ResponseEntity.ok(ApiResponse.success("Step added", service.addItem(tenant(), caller(), id, request.text())));
    }

    // ── worker (or a supervisor on the worker's behalf) ──────────────────

    @PostMapping("/job-cards/{id}/start")
    @PreAuthorize("hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> start(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Job card started", service.start(tenant(), caller(), id)));
    }

    @PostMapping("/job-cards/{id}/submit")
    @PreAuthorize("hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> submit(@PathVariable UUID id, @Valid @RequestBody JobCardRequests.Submit request) {
        return ResponseEntity.ok(ApiResponse.success("Job card handed in", service.submit(tenant(), caller(), id, request.note())));
    }

    @PatchMapping("/job-cards/{id}/checklist/{itemId}")
    @PreAuthorize("hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> tick(@PathVariable UUID id, @PathVariable UUID itemId,
                                                              @Valid @RequestBody JobCardRequests.TickItem request) {
        return ResponseEntity.ok(ApiResponse.success("Step updated", service.tick(tenant(), caller(), id, itemId, request.done())));
    }

    @PostMapping("/job-cards/{id}/time")
    @PreAuthorize("hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> addTime(@PathVariable UUID id, @Valid @RequestBody JobCardRequests.AddTime request) {
        return ResponseEntity.ok(ApiResponse.success("Hours added", service.addTime(tenant(), caller(), id, request)));
    }

    @DeleteMapping("/job-cards/{id}/time/{timeId}")
    @PreAuthorize("hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<JobCardResponse>> removeTime(@PathVariable UUID id, @PathVariable UUID timeId) {
        return ResponseEntity.ok(ApiResponse.success("Hours removed", service.removeTime(tenant(), caller(), id, timeId)));
    }

    // ── photos ───────────────────────────────────────────────────────────

    @PostMapping(value = "/job-cards/{id}/evidence", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    @Operation(summary = "Attach a photo to a job card")
    public ResponseEntity<ApiResponse<EvidenceResponse>> attachEvidence(
            @PathVariable UUID id, @RequestParam("file") MultipartFile file, @RequestParam(defaultValue = "PHOTO") String evidenceType) {
        TenantId tenantId = tenant();
        service.requireMayAddPhoto(tenantId, caller(), id);
        return ResponseEntity.ok(ApiResponse.success(evidenceFacade.attach(tenantId, file, evidenceType, SOURCE_MODULE,
                AgJobCardService.ENTITY_TYPE, id, null, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/job-cards/{id}/evidence")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<ApiResponse<List<EvidenceResponse>>> listEvidence(@PathVariable UUID id) {
        TenantId tenantId = tenant();
        service.requireMayViewPhotos(tenantId, caller(), id);
        return ResponseEntity.ok(ApiResponse.success(evidenceFacade.listFor(tenantId, SOURCE_MODULE, AgJobCardService.ENTITY_TYPE, id)));
    }

    @GetMapping("/job-cards/evidence/{evidenceId}/download")
    @PreAuthorize("hasAuthority('AGRICULTURE_READ') and hasAnyAuthority('AGRICULTURE_TASK_EXECUTE', 'AGRICULTURE_TASK_MANAGE')")
    public ResponseEntity<byte[]> downloadEvidence(@PathVariable UUID evidenceId) {
        TenantId tenantId = tenant();
        service.requireMayViewPhotos(tenantId, caller(), service.cardOfEvidence(tenantId, evidenceId));
        return AgEvidenceResponses.download(evidenceFacade.downloadScoped(tenantId, SOURCE_MODULE, AgJobCardService.ENTITY_TYPE, evidenceId));
    }
}
