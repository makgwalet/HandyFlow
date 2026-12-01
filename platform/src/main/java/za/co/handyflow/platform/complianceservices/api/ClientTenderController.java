package za.co.handyflow.platform.complianceservices.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.application.internal.ClientTenderService;
import za.co.handyflow.platform.complianceservices.application.internal.ClientTenderSnapshotService;
import za.co.handyflow.platform.complianceservices.application.internal.ClientTenderPersonnelService;
import za.co.handyflow.platform.complianceservices.application.internal.ClientTenderPdfService;
import za.co.handyflow.platform.complianceservices.dto.*;
import za.co.handyflow.platform.businessreadiness.ReadinessAssessment;
import za.co.handyflow.platform.complianceservices.application.internal.ClientTenderReadinessService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/compliance-services")
@RequiredArgsConstructor
@Tag(name = "Compliance Services - Client Tenders", description = "Tender workspace for a specific client — lifecycle, requirement matrix")
public class ClientTenderController {

    private final ClientTenderService tenderService;
    private final ClientTenderSnapshotService snapshotService;
    private final ClientTenderPersonnelService personnelService;
    private final ClientTenderPdfService pdfService;
    private final ClientTenderReadinessService readinessService;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/tenders")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<Page<ClientTenderResponse>>> getTenders(
            @PathVariable UUID clientId, @RequestParam(required = false) String status,
            @PageableDefault(size = 20) Pageable pageable) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(
                tenderService.getTenders(TenantContext.getTenantIdAsObject(), clientId, status, pageable)));
    }

    @GetMapping("/tenders/{id}")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<ClientTenderResponse>> getTender(@PathVariable UUID id) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(
                tenderService.getTender(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{clientId}/tenders")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    @Operation(summary = "Create a new tender for this client — assigns a CTND-prefixed tender number")
    public ResponseEntity<ApiResponse<ClientTenderResponse>> create(
            @PathVariable UUID clientId, @Valid @RequestBody CreateClientTenderRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Tender created",
                tenderService.create(TenantContext.getTenantIdAsObject(), clientId, request, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/tenders/{id}/transition")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<ClientTenderResponse>> transition(
            @PathVariable UUID id, @Valid @RequestBody TransitionClientTenderRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Tender status updated",
                tenderService.transition(TenantContext.getTenantIdAsObject(), id, request, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/tenders/{id}/outcome")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<ClientTenderResponse>> recordOutcome(
            @PathVariable UUID id, @Valid @RequestBody RecordClientTenderOutcomeRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Tender outcome recorded",
                tenderService.recordOutcome(TenantContext.getTenantIdAsObject(), id, request, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/tenders/{id}/requirements")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<List<ClientTenderRequirementResponse>>> getRequirements(@PathVariable UUID id) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(
                tenderService.getRequirements(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/tenders/{id}/readiness")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    @Operation(summary = "Judge this client tender's requirements against the registrations and documents the CLIENT holds",
            description = "Read-only. The same rules as for your own tenders, applied to the client's own records as of the closing date (or today if none). "
                    + "It never changes a requirement's status.")
    public ResponseEntity<ApiResponse<ReadinessAssessment>> getReadiness(@PathVariable UUID id) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(readinessService.assess(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/tenders/{id}/requirements")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<ClientTenderRequirementResponse>> addRequirement(
            @PathVariable UUID id, @Valid @RequestBody CreateClientTenderRequirementRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Requirement added",
                tenderService.addRequirement(TenantContext.getTenantIdAsObject(), id, request, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/tenders/requirements/{requirementId}/status")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<ClientTenderRequirementResponse>> updateRequirementStatus(
            @PathVariable UUID requirementId, @Valid @RequestBody UpdateClientTenderRequirementStatusRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Requirement status updated",
                tenderService.updateRequirementStatus(TenantContext.getTenantIdAsObject(), requirementId, request,
                        TenantContext.getCurrentUserId())));
    }

    @PutMapping("/tenders/requirements/{requirementId}/flags")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<ClientTenderRequirementResponse>> updateRequirementFlags(
            @PathVariable UUID requirementId, @Valid @RequestBody UpdateClientTenderRequirementFlagsRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Requirement updated",
                tenderService.updateRequirementFlags(TenantContext.getTenantIdAsObject(), requirementId, request, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/tenders/{id}/snapshots")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    @Operation(summary = "Every frozen submission record for this tender, most recent first")
    public ResponseEntity<ApiResponse<List<ClientTenderSnapshotResponse>>> getSnapshots(@PathVariable UUID id) {
        featureGuard.requireModule("complianceservices");
        // the frozen record includes the price schedule; pricing is for MANAGE/ADMIN only, so everyone else gets the record without it
        boolean pricing = mayViewPricing();
        return ResponseEntity.ok(ApiResponse.success(snapshotService.getSnapshots(TenantContext.getTenantIdAsObject(), id).stream()
                .map(s -> pricing ? s : s.withoutPricing()).toList()));
    }

    @GetMapping("/tenders/snapshots/{snapshotId}")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    @Operation(summary = "Exactly what was submitted — a frozen record, never affected by later changes")
    public ResponseEntity<ApiResponse<ClientTenderSnapshotResponse>> getSnapshot(@PathVariable UUID snapshotId) {
        featureGuard.requireModule("complianceservices");
        ClientTenderSnapshotResponse snapshot = snapshotService.getSnapshot(TenantContext.getTenantIdAsObject(), snapshotId);
        return ResponseEntity.ok(ApiResponse.success(mayViewPricing() ? snapshot : snapshot.withoutPricing()));
    }

    // ── Personnel — referenced from THIS TENANT's own HR, not the client ────

    @GetMapping("/tenders/{id}/personnel")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    @Operation(summary = "Key personnel put forward on this client's tender — this tenant's own staff, looked up live from HR")
    public ResponseEntity<ApiResponse<List<ClientTenderPersonnelResponse>>> getPersonnel(@PathVariable UUID id) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success(
                personnelService.getPersonnel(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/tenders/{id}/personnel")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    @Operation(summary = "Reference an existing HR employee as key personnel for this client's tender")
    public ResponseEntity<ApiResponse<ClientTenderPersonnelResponse>> addPersonnel(
            @PathVariable UUID id, @Valid @RequestBody AddClientTenderPersonnelRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Personnel added",
                personnelService.addPersonnel(TenantContext.getTenantIdAsObject(), id, request,
                        TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/tenders/personnel/{personnelId}")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> removePersonnel(@PathVariable UUID personnelId) {
        featureGuard.requireModule("complianceservices");
        personnelService.removePersonnel(TenantContext.getTenantIdAsObject(), personnelId);
        return ResponseEntity.ok(ApiResponse.success("Personnel removed", null));
    }

    // ── PDF export ────────────────────────────────────────────────────────────

    @GetMapping("/tenders/{id}/export")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')")
    @Operation(summary = "Tender Summary PDF for this client — current live state (requirement matrix + key personnel); includePricing adds the price schedule (MANAGE or ADMIN only)")
    public ResponseEntity<byte[]> exportPdf(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean includePricing) {
        featureGuard.requireModule("complianceservices");
        // pricing is commercially sensitive: asking for it without the right is refused, never quietly left out
        if (includePricing && !mayViewPricing()) throw new org.springframework.security.access.AccessDeniedException("Pricing is only available to people who can manage client tenders.");
        byte[] pdf = pdfService.generateTenderSummaryPdf(TenantContext.getTenantIdAsObject(), id, includePricing);
        return ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.APPLICATION_PDF)
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"client-tender-summary-" + id + (includePricing ? "-with-pricing" : "") + ".pdf\"")
                .header(org.springframework.http.HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate")
                .contentLength(pdf.length)
                .body(pdf);
    }

    private static boolean mayViewPricing() {
        org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("COMPLIANCE_SERVICES_MANAGE") || a.getAuthority().equals("COMPLIANCE_SERVICES_ADMIN"));
    }
}
