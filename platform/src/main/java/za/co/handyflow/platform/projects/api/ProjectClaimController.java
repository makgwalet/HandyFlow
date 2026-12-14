package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.projects.application.internal.ProjectClaimService;
import za.co.handyflow.platform.projects.dto.ClaimDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Contract lines and progress claims. Both routes contain a cost segment ("contract-lines", "claims"), so the access interceptor
 * already limits them to project roles with cost visibility, and every method here asks for PM_COST_READ as well.
 */
@Validated
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
@RequiredArgsConstructor
@Tag(name = "Progress claims", description = "Contract lines and progress claims")
public class ProjectClaimController {

    private static final String READ  = "hasAuthority('PM_READ') and hasAuthority('PM_COST_READ')";
    private static final String WRITE = "hasAuthority('PM_WRITE') and hasAuthority('PM_COST_READ')";

    private final ProjectClaimService service;

    @GetMapping("/contract-lines")
    @PreAuthorize(READ)
    @Operation(summary = "The project's contract lines (schedule of values) with what claims count on each")
    public ResponseEntity<ApiResponse<List<ContractLineResponse>>> contractLines(@PathVariable UUID projectId) {
        return ok(service.contractLines(tenant(), projectId));
    }

    @PostMapping("/contract-lines")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ContractLineResponse>> addLine(@PathVariable UUID projectId, @Valid @RequestBody ContractLineRequest req) {
        return ok(service.addLine(tenant(), projectId, req));
    }

    @PutMapping("/contract-lines/{lineId}")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ContractLineResponse>> updateLine(@PathVariable UUID projectId, @PathVariable UUID lineId,
                                                                       @Valid @RequestBody ContractLineRequest req) {
        return ok(service.updateLine(tenant(), projectId, lineId, req));
    }

    @DeleteMapping("/contract-lines/{lineId}")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<Void>> deleteLine(@PathVariable UUID projectId, @PathVariable UUID lineId) {
        service.deleteLine(tenant(), projectId, lineId);
        return ResponseEntity.ok(ApiResponse.success("Removed", null));
    }

    @PostMapping("/contract-lines/import")
    @PreAuthorize(WRITE)
    @Operation(summary = "Read a bill of quantities (CSV or pasted from Excel); with commit=true add its lines as contract lines")
    public ResponseEntity<ApiResponse<BoqImportResult>> importBoq(@PathVariable UUID projectId, @Valid @RequestBody BoqImportRequest req) {
        return ok(service.importBoq(tenant(), projectId, req));
    }

    @PostMapping("/contract-lines/quick-start")
    @PreAuthorize(WRITE)
    @Operation(summary = "One line, 'Contract works', for the project's contract value")
    public ResponseEntity<ApiResponse<List<ContractLineResponse>>> quickStart(@PathVariable UUID projectId) {
        return ok(service.quickStart(tenant(), projectId));
    }

    @PostMapping("/contract-lines/add-variations")
    @PreAuthorize(WRITE)
    @Operation(summary = "Add each approved, priced change order as a contract line at its price")
    public ResponseEntity<ApiResponse<List<ContractLineResponse>>> addVariations(@PathVariable UUID projectId) {
        return ok(service.addVariations(tenant(), projectId));
    }

    @GetMapping("/claims")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<ClaimResponse>>> claims(@PathVariable UUID projectId) {
        return ok(service.claims(tenant(), projectId));
    }

    @GetMapping("/claims/{claimId}")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<ClaimDetail>> detail(@PathVariable UUID projectId, @PathVariable UUID claimId) {
        return ok(service.detail(tenant(), projectId, claimId));
    }

    @PostMapping("/claims")
    @PreAuthorize(WRITE)
    @Operation(summary = "Start the next claim as a draft; every line begins at what the previous claim counted")
    public ResponseEntity<ApiResponse<ClaimDetail>> create(@PathVariable UUID projectId, @Valid @RequestBody CreateClaimRequest req) {
        return ok(service.create(tenant(), projectId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @PutMapping("/claims/{claimId}")
    @PreAuthorize(WRITE)
    @Operation(summary = "Change a draft claim: period, retention, notes and the amount complete on each line")
    public ResponseEntity<ApiResponse<ClaimDetail>> update(@PathVariable UUID projectId, @PathVariable UUID claimId,
                                                           @Valid @RequestBody UpdateClaimRequest req) {
        return ok(service.update(tenant(), projectId, claimId, req));
    }

    @PostMapping("/claims/{claimId}/submit")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ClaimDetail>> submit(@PathVariable UUID projectId, @PathVariable UUID claimId) {
        return ok(service.submit(tenant(), projectId, claimId));
    }

    @PostMapping("/claims/{claimId}/cancel")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ClaimDetail>> cancel(@PathVariable UUID projectId, @PathVariable UUID claimId) {
        return ok(service.cancel(tenant(), projectId, claimId));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success("Success", body)); }
    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
}
