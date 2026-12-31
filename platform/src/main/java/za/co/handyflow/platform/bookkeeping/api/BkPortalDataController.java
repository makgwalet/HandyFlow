package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.bookkeeping.application.internal.BkPortalDataService;
import za.co.handyflow.platform.bookkeeping.application.internal.BkPortalRequestService;
import za.co.handyflow.platform.bookkeeping.application.internal.BkRequestFileService;
import za.co.handyflow.platform.bookkeeping.domain.model.BkInvoice;
import za.co.handyflow.platform.bookkeeping.domain.model.BkTimeEntry;
import za.co.handyflow.platform.bookkeeping.dto.BkInvoiceResponse;
import za.co.handyflow.platform.bookkeeping.dto.BkTimeEntryResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Client-facing reads, gated by the portal JWT (not the staff
 * BOOKKEEPING_* authorities) — same {@code PORTAL_USER} authority
 * convention every sibling portal-data controller in this codebase uses,
 * and the same "PortalJwtFilter stores the portal user's ID as the
 * Authentication principal" mechanism confirmed there. No FeatureGuard
 * here either, matching that same confirmed convention.
 */
@RestController
@RequestMapping("/api/v1/bookkeeping/portal/me")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping Client Portal - Data", description = "What a logged-in client contact can see about their own organization")
public class BkPortalDataController {

    private final BkPortalDataService portalDataService;
    private final BkPortalRequestService requestService;
    private final BkRequestFileService fileService;

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    @Operation(summary = "This client's own invoices")
    public ResponseEntity<ApiResponse<List<BkInvoiceResponse>>> getMyInvoices() {
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        List<BkInvoiceResponse> invoices = portalDataService.getMyInvoices(tenantId, getPortalUserId())
                .stream().map(this::toResponse).toList();
        return ResponseEntity.ok(ApiResponse.success(invoices));
    }

    @GetMapping("/time-entries")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    @Operation(summary = "This client's own logged time")
    public ResponseEntity<ApiResponse<Page<BkTimeEntryResponse>>> getMyTimeEntries(@PageableDefault(size = 20) Pageable pageable) {
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                portalDataService.getMyTimeEntries(tenantId, getPortalUserId(), pageable).map(this::toResponse)));
    }

    @GetMapping("/requests")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    @Operation(summary = "What the practice has asked this client for")
    public ResponseEntity<ApiResponse<List<BkPortalRequestService.Request>>> getMyRequests() {
        return ResponseEntity.ok(ApiResponse.success(requestService.mine(TenantContext.getTenantIdAsObject(), getPortalUserId())));
    }

    @PostMapping("/requests/{id}/answer")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    @Operation(summary = "Answer a request: say what happened, or where the document is")
    public ResponseEntity<ApiResponse<List<BkPortalRequestService.Request>>> answerRequest(@PathVariable UUID id,
            @RequestBody BkPortalRequestService.AnswerRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Thank you, your answer has been sent",
                requestService.answer(TenantContext.getTenantIdAsObject(), getPortalUserId(), id, request)));
    }

    @GetMapping("/requests/{id}/files")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    @Operation(summary = "The files this client has already sent for one request")
    public ResponseEntity<ApiResponse<List<BkRequestFileService.FileInfo>>> getRequestFiles(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(fileService.listMine(TenantContext.getTenantIdAsObject(), getPortalUserId(), id)));
    }

    @PostMapping(value = "/requests/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    @Operation(summary = "Send a file in answer to an open request (PDF, image, Word or Excel; up to 5 files of 10 MB)")
    public ResponseEntity<ApiResponse<List<BkRequestFileService.FileInfo>>> sendRequestFile(@PathVariable UUID id, @RequestPart("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("File sent", fileService.upload(TenantContext.getTenantIdAsObject(), getPortalUserId(), id, file)));
    }

    @DeleteMapping("/requests/{id}/files/{fileId}")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    @Operation(summary = "Take back a file sent for a request, while the request is still open")
    public ResponseEntity<ApiResponse<List<BkRequestFileService.FileInfo>>> removeRequestFile(@PathVariable UUID id, @PathVariable UUID fileId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("File removed", fileService.remove(TenantContext.getTenantIdAsObject(), getPortalUserId(), id, fileId)));
    }

    /** PortalJwtFilter stores the portal user's ID (UUID string) as the Authentication principal — confirmed against every sibling portal-data controller's own identical helper. */
    private UUID getPortalUserId() {
        try {
            return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
        } catch (Exception e) {
            throw new HandyFlowException("Invalid portal session", HttpStatus.UNAUTHORIZED, "INVALID_PORTAL_SESSION");
        }
    }

    private BkInvoiceResponse toResponse(BkInvoice i) {
        return new BkInvoiceResponse(i.getId(), i.getClientId(), i.getInvoiceNumber(), i.getPeriodStart(), i.getPeriodEnd(),
                i.getIssueDate(), i.getDueDate(), i.getSubtotal(), i.getVatAmount(), i.getTotal(), i.getAmountPaid(),
                i.balance(), i.getStatus(), i.getCreatedAt(), i.getVatType(), i.getVatRate(), i.getVatReason());
    }

    private BkTimeEntryResponse toResponse(BkTimeEntry t) {
        return new BkTimeEntryResponse(t.getId(), t.getClientId(), t.getPractitionerId(), t.getPractitionerName(),
                t.getEntryDate(), t.getActivityType(), t.getDescription(), t.getHours(), t.getHourlyRate(),
                t.lineTotal(), t.isBillable(), t.getStatus(), t.getInvoiceId(), t.getCreatedAt());
    }
}
