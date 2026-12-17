// security/api/ArmouryController.java

package za.co.handyflow.platform.security.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.security.application.internal.ArmouryPdfService;
import za.co.handyflow.platform.security.application.internal.ArmouryService;
import za.co.handyflow.platform.security.domain.model.ArmouryLog;
import za.co.handyflow.platform.security.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * DECISION (product owner, Armoury-in-Shield question): stays on this
 * tenant-JWT surface only — deliberately not guard-facing. See
 * ArmouryService's own class comment for the full reasoning; this
 * class's own SECURITY_MANAGE/SECURITY_ADMIN gates below are the
 * enforcement of that decision, not incidental to it.
 */
@Tag(name = "Security - Armoury")
@RestController
@RequestMapping("/api/v1/security/armoury")
@RequiredArgsConstructor
public class ArmouryController {

    private final ArmouryService    armouryService;
    private final ArmouryPdfService armouryPdfService;


    /** Optional so a controller built by hand still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.security.application.internal.SiteScopeService scope;


    /** Only a user with access to the whole company may use this: the records are not tied to one site. */
    private void wholeCompany() {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.checkUnrestricted(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId());
    }



    // ── Register CRUD ──────────────────────────────────────────────────────────

    @GetMapping
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "List all active (non-decommissioned) firearms")
    public ResponseEntity<ApiResponse<Page<ArmouryResponse>>> getAll(Pageable pageable) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(armouryService.getAll(tenantId, pageable)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "Get a single firearm's current record")
    public ResponseEntity<ApiResponse<ArmouryResponse>> getById(@PathVariable UUID id) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(armouryService.getById(tenantId, id)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SECURITY_ARMOURY_ADMIN')")
    @Operation(
            summary = "Register a new firearm in the armoury",
            description = "Serial number must be unique per tenant. License expiry is " +
                    "mandatory — issue() hard-blocks once it passes.")
    public ResponseEntity<ApiResponse<ArmouryResponse>> register(
            @Valid @RequestBody RegisterFirearmRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(armouryService.register(tenantId, req)));
    }

    @PutMapping("/{id}/license")
    @PreAuthorize("hasAuthority('SECURITY_ARMOURY_ADMIN')")
    @Operation(summary = "Update a firearm's SAPS license details (e.g. after renewal)")
    public ResponseEntity<ApiResponse<ArmouryResponse>> updateLicense(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateFirearmLicenseRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.updateLicense(tenantId, id, req)));
    }

    @PostMapping("/{id}/service")
    @PreAuthorize("hasAuthority('SECURITY_ARMOURY_ADMIN')")
    @Operation(summary = "Record a maintenance/service event for a firearm")
    public ResponseEntity<ApiResponse<ArmouryResponse>> recordService(
            @PathVariable UUID id,
            @Valid @RequestBody ServiceFirearmRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.recordService(tenantId, id, req)));
    }

    @PostMapping("/{id}/saps-case")
    @PreAuthorize("hasAuthority('SECURITY_ARMOURY_ADMIN')")
    @Operation(summary = "Record the SAPS case number for a lost or stolen firearm")
    public ResponseEntity<ApiResponse<ArmouryResponse>> recordSapsCase(
            @PathVariable UUID id,
            @Valid @RequestBody RecordSapsCaseRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.recordSapsCase(tenantId, id, req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/report-lost")
    @PreAuthorize("hasAuthority('SECURITY_ARMOURY_ADMIN')")
    @Operation(
            summary = "Report a firearm lost or stolen",
            description = "Sets status to LOST — terminal until manually resolved by support. " +
                    "Cannot be re-issued from this state.")
    public ResponseEntity<ApiResponse<ArmouryResponse>> reportLost(
            @PathVariable UUID id,
            @Valid @RequestBody ReportLostFirearmRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.reportLost(tenantId, id, req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/decommission")
    @PreAuthorize("hasAuthority('SECURITY_ARMOURY_ADMIN')")
    @Operation(
            summary = "Permanently retire a firearm from service",
            description = "Cannot decommission a firearm that is currently ISSUED — return it first.")
    public ResponseEntity<ApiResponse<ArmouryResponse>> decommission(
            @PathVariable UUID id,
            @Valid @RequestBody DecommissionFirearmRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.decommission(tenantId, id, req)));
    }

    // ── Witnessed Issue / Return ───────────────────────────────────────────────

    @PostMapping("/{id}/issue")
    @PreAuthorize("hasAuthority('SECURITY_ARMOURY_ISSUE')")
    @Operation(
            summary = "Issue a firearm to a guard (mandatory two-person witness)",
            description = """
            Hard-blocks (not advisory) if: license expired, firearm not
            IN_ARMOURY, receiving guard's firearm competency expired/unset,
            or witness is the same guard / inactive / not found.
            Firearms Control Act compliance requires verifiable chain of
            custody — this is the one resource type where the witness step
            cannot be skipped, unlike the optional witness on the generic
            Phase 2 resource custody checkout.
            """)
    public ResponseEntity<ApiResponse<ArmouryResponse>> issue(
            @PathVariable UUID id,
            @Valid @RequestBody IssueFirearmRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.issue(tenantId, id, req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/return")
    @PreAuthorize("hasAuthority('SECURITY_ARMOURY_ISSUE')")
    @Operation(summary = "Return an issued firearm to the armoury (mandatory two-person witness)")
    public ResponseEntity<ApiResponse<ArmouryResponse>> returnFirearm(
            @PathVariable UUID id,
            @Valid @RequestBody ReturnFirearmRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.returnFirearm(tenantId, id, req, TenantContext.getCurrentUserId())));
    }

    // ── History & Guard Queries ────────────────────────────────────────────────

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "Full issue/return history for a firearm",
            description = "Immutable audit trail — every event, witness, and timestamp " +
                    "since the firearm was registered.")
    public ResponseEntity<ApiResponse<List<ArmouryLog>>> getHistory(@PathVariable UUID id) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.getHistory(tenantId, id)));
    }

    @GetMapping("/{id}/history/pdf")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(
            summary = "Firearm chain-of-custody PDF",
            description = "Exportable version of the immutable issue/return audit trail, " +
                    "branded with the tenant's logo/company name — the kind of document a " +
                    "SAPS Firearms Control Act audit would ask for.")
    public ResponseEntity<byte[]> getHistoryPdf(@PathVariable UUID id) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        ArmouryResponse firearm = armouryService.getById(tenantId, id);
        List<ArmouryLog> history = armouryService.getHistory(tenantId, id);
        byte[] pdf = armouryPdfService.chainOfCustodyPdf(firearm, history, tenantId);
        return pdfResponse(pdf, "chain-of-custody-" + firearm.firearmSerial()
                .replaceAll("[^a-zA-Z0-9]", "-") + ".pdf");
    }

    @GetMapping("/guard/{guardId}")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "Firearms currently issued to a specific guard")
    public ResponseEntity<ApiResponse<List<ArmouryResponse>>> getIssuedToGuard(
            @PathVariable UUID guardId) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                armouryService.getIssuedToGuard(tenantId, guardId)));
    }

    // ── Guard Firearm Competency ───────────────────────────────────────────────

    @PostMapping("/guard/{guardId}/competency")
    @PreAuthorize("hasAuthority('SECURITY_MANAGE')")
    @Operation(
            summary = "Set a guard's firearm competency certificate",
            description = "Required before issue() will succeed for that guard. " +
                    "Same expiry-gating pattern as PSiRA grading.")
    public ResponseEntity<ApiResponse<Void>> setGuardCompetency(
            @PathVariable UUID guardId,
            @Valid @RequestBody SetFirearmCompetencyRequest req) {
        wholeCompany();
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        armouryService.setGuardCompetency(tenantId, guardId, req);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private ResponseEntity<byte[]> pdfResponse(byte[] pdf, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        headers.setContentLength(pdf.length);
        return ResponseEntity.ok().headers(headers).body(pdf);
    }
}