package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.creative.application.internal.CreativeFileRules;
import za.co.handyflow.platform.creative.application.internal.CreativeService;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Design jobs, proof approvals and deliverable management")
public class CreativeController {

    private final CreativeService creativeService;
    private final za.co.handyflow.platform.creative.application.internal.CreativeDeliveryService deliveryService;
    private final za.co.handyflow.platform.creative.application.internal.CreativePortalService portalService;
    private final za.co.handyflow.platform.shared.RateLimiter rateLimiter;
    private final za.co.handyflow.platform.creative.application.internal.CreativePdfGenerator pdfGenerator;

    // ── Summary ───────────────────────────────────────────────────────────────

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Creative dashboard — job counts by status")
    public ResponseEntity<ApiResponse<CreativeSummaryResponse>> getSummary() {
        return ResponseEntity.ok(ApiResponse.success(
                creativeService.getSummary(TenantContext.getTenantIdAsObject())));
    }

    // ── Jobs ──────────────────────────────────────────────────────────────────

    @GetMapping("/jobs")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "List jobs — filter by status: BRIEFING|IN_PROGRESS|AWAITING_APPROVAL|IN_REVISION|APPROVED|DELIVERED|INVOICED")
    public ResponseEntity<ApiResponse<Page<JobResponse>>> getJobs(
            @RequestParam(required = false) String status,
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                creativeService.getJobs(TenantContext.getTenantIdAsObject(), status, pageable)));
    }

    @GetMapping("/jobs/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Get job detail")
    public ResponseEntity<ApiResponse<JobResponse>> getJob(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                creativeService.getJob(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/jobs")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Create a new creative job")
    public ResponseEntity<ApiResponse<JobResponse>> createJob(
            @Valid @RequestBody CreateJobRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Job created",
                creativeService.createJob(TenantContext.getTenantIdAsObject(),
                        TenantContext.getCurrentUserId(), req)));
    }

    @PutMapping("/jobs/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Update job details")
    public ResponseEntity<ApiResponse<JobResponse>> updateJob(
            @PathVariable UUID id,
            @RequestBody UpdateJobRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Job updated",
                creativeService.updateJob(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/jobs/{id}/action/{action}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Update job status — action: START | SEND | REVISE | APPROVE | DELIVER | CANCEL")
    public ResponseEntity<ApiResponse<JobResponse>> updateStatus(
            @PathVariable UUID id,
            @PathVariable String action,
            @Valid @RequestBody(required = false) RevisionRequest body) {
        return ResponseEntity.ok(ApiResponse.success("Status updated",
                creativeService.updateStatus(TenantContext.getTenantIdAsObject(), id, action, body == null ? null : body.reason())));
    }

    @DeleteMapping("/jobs/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Soft delete a job")
    public ResponseEntity<ApiResponse<Void>> deleteJob(@PathVariable UUID id) {
        creativeService.deleteJob(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Job deleted", null));
    }

    // ── Quote ─────────────────────────────────────────────────────────────────

    @PostMapping("/jobs/{jobId}/quote")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_FINANCE')")
    @Operation(summary = "Raise a draft quote in Invoicing for this job. It is not sent; a person reviews and sends it there")
    public ResponseEntity<ApiResponse<JobQuoteResponse>> createQuote(
            @PathVariable UUID jobId, @Valid @RequestBody CreateJobQuoteRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Draft quote created",
                creativeService.createQuote(TenantContext.getTenantIdAsObject(), jobId, req)));
    }

    @GetMapping("/jobs/{jobId}/quote")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "The quote raised for this job, with its current status in Invoicing; 404 when none")
    public ResponseEntity<ApiResponse<JobQuoteResponse>> getQuote(@PathVariable UUID jobId) {
        return creativeService.getQuote(TenantContext.getTenantIdAsObject(), jobId)
                .map(q -> ResponseEntity.ok(ApiResponse.success(q)))
                .orElseThrow(() -> new za.co.handyflow.platform.shared.ResourceNotFoundException("Quote for job", jobId.toString()));
    }

    @PostMapping("/jobs/{jobId}/invoice")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_FINANCE')")
    @Operation(summary = "Raise a draft invoice from the job's accepted quote: the whole remainder, or a part such as a deposit")
    public ResponseEntity<ApiResponse<JobInvoiceResponse>> invoiceJob(
            @PathVariable UUID jobId, @Valid @RequestBody(required = false) InvoiceJobRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Draft invoice created",
                creativeService.invoiceJob(TenantContext.getTenantIdAsObject(), jobId, req)));
    }

    // ── Proofs ────────────────────────────────────────────────────────────────

    @GetMapping("/jobs/{jobId}/proofs")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "List all proof versions for a job")
    public ResponseEntity<ApiResponse<List<ProofResponse>>> getProofs(
            @PathVariable UUID jobId) {
        return ResponseEntity.ok(ApiResponse.success(
                creativeService.getProofs(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @PostMapping("/jobs/{jobId}/proofs")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Upload a new proof version — supersedes any pending proofs, auto-advances job to AWAITING_APPROVAL")
    public ResponseEntity<ApiResponse<ProofResponse>> uploadProof(
            @PathVariable UUID jobId,
            @Valid @RequestBody UploadProofRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Proof uploaded",
                creativeService.uploadProof(TenantContext.getTenantIdAsObject(), jobId, req,
                        TenantContext.getCurrentUserId())));
    }

    @GetMapping("/jobs/{jobId}/proofs/{proofId}/file")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "A proof's file, for staff preview and version comparison")
    public ResponseEntity<byte[]> getProofFile(@PathVariable UUID jobId, @PathVariable UUID proofId) {
        return fileResponse(creativeService.getProofFile(TenantContext.getTenantIdAsObject(), jobId, proofId));
    }

    @GetMapping("/jobs/{jobId}/proofs/{proofId}/certificate")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Certificate of approval (PDF) for an approved proof: who approved, when, and the checksum of the approved file")
    public ResponseEntity<byte[]> approvalCertificate(@PathVariable UUID jobId, @PathVariable UUID proofId) {
        byte[] pdf = pdfGenerator.generateApprovalCertificate(TenantContext.getTenantIdAsObject(), jobId, proofId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("approval-certificate.pdf").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(pdf);
    }

    // NEW: opts a PENDING, not-yet-sent proof into multi-stakeholder
    // approval — "marketing manager approves, then legal approves"
    // (SEQUENTIAL) or "both need to sign off, in either order" (PARALLEL).
    // Must be called before /send — see CreativeService.configureApprovers
    // for why. SINGLE-mode proofs (the default, unchanged existing
    // behaviour) never need this called at all.
    @PostMapping("/jobs/{jobId}/proofs/{proofId}/approvers")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    @Operation(summary = "Configure multi-stakeholder approval (SEQUENTIAL or PARALLEL) for a proof before sending it")
    public ResponseEntity<ApiResponse<ProofResponse>> configureApprovers(
            @PathVariable UUID jobId,
            @PathVariable UUID proofId,
            @Valid @RequestBody ConfigureApprovalRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Approval chain configured",
                creativeService.configureApprovers(TenantContext.getTenantIdAsObject(),
                        jobId, proofId, req)));
    }

    @PostMapping("/jobs/{jobId}/proofs/{proofId}/send")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    @Operation(summary = "Send proof to client via email with approval link")
    public ResponseEntity<ApiResponse<ProofResponse>> sendProof(
            @PathVariable UUID jobId,
            @PathVariable UUID proofId,
            @Valid @RequestBody SendProofRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Proof sent to " + req.email(),
                creativeService.sendProofToClient(TenantContext.getTenantIdAsObject(),
                        jobId, proofId, req)));
    }

    @PostMapping("/jobs/{jobId}/proofs/{proofId}/comments")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    @Operation(summary = "Add a team comment on a proof")
    public ResponseEntity<ApiResponse<ProofResponse>> addTeamComment(
            @PathVariable UUID jobId,
            @PathVariable UUID proofId,
            @Valid @RequestBody AddCommentRequest req) {
        // Fetch team member name from context
        String memberName = fetchUserName(TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Comment added",
                creativeService.addTeamComment(TenantContext.getTenantIdAsObject(),
                        jobId, proofId, req, memberName)));
    }

    // ── Deliverables ──────────────────────────────────────────────────────────

    @GetMapping("/jobs/{jobId}/deliverables")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "List final deliverables for a job")
    public ResponseEntity<ApiResponse<List<DeliverableResponse>>> getDeliverables(
            @PathVariable UUID jobId) {
        return ResponseEntity.ok(ApiResponse.success(
                creativeService.getDeliverables(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @GetMapping("/jobs/{jobId}/deliverables/{deliverableId}/file")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Download a final deliverable file")
    public ResponseEntity<byte[]> getDeliverableFile(@PathVariable UUID jobId, @PathVariable UUID deliverableId) {
        return fileResponse(creativeService.getDeliverableFile(TenantContext.getTenantIdAsObject(), jobId, deliverableId));
    }

    /**
     * Serves stored bytes. The content type is the one the file name earns, never one the uploader supplied; a file whose name is not on the accepted list
     * (an older upload) is served as a download only. nosniff stops a browser second-guessing the type.
     */
    private static ResponseEntity<byte[]> fileResponse(CreativeService.ProofFile file) {
        boolean inline = CreativeFileRules.inlineAllowed(file.fileName());
        String name = file.fileName() == null || file.fileName().isBlank() ? "file" : file.fileName();
        ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(name, java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(file.content());
    }

    @PostMapping("/jobs/{jobId}/deliverables")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Upload a final deliverable file — auto-advances APPROVED jobs to DELIVERED")
    public ResponseEntity<ApiResponse<DeliverableResponse>> addDeliverable(
            @PathVariable UUID jobId,
            @Valid @RequestBody AddDeliverableRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Deliverable uploaded",
                creativeService.addDeliverable(TenantContext.getTenantIdAsObject(), jobId, req,
                        TenantContext.getCurrentUserId())));
    }

    // ── PUBLIC approval endpoints (no auth — token in URL) ────────────────────
    // WHY no @PreAuthorize? These are accessed by the client (external person)
    // who has a secure token in the URL but no HandyFlow account.
    // SecurityConfig has /api/v1/creative/approve/** in permitAll().

    @GetMapping("/approve/{token}")
    @Operation(summary = "PUBLIC — View proof by approval token (client portal)")
    public ResponseEntity<ApiResponse<PublicProofResponse>> viewProofByToken(
            @PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.success(
                creativeService.getProofByToken(token)));
    }

    @PostMapping("/approve/{token}/approve")
    @Operation(summary = "PUBLIC — Client approves proof")
    public ResponseEntity<ApiResponse<Void>> approveProof(
            @PathVariable String token,
            @Valid @RequestBody ApproveProofRequest req,
            HttpServletRequest httpRequest) {
        String clientIp = getClientIp(httpRequest);
        creativeService.approveProofByToken(token, req, clientIp);
        return ResponseEntity.ok(ApiResponse.success("Proof approved. Thank you!", null));
    }

    @PostMapping("/approve/{token}/reject")
    @Operation(summary = "PUBLIC — Client rejects proof with reason")
    public ResponseEntity<ApiResponse<Void>> rejectProof(
            @PathVariable String token,
            @Valid @RequestBody RejectProofRequest req) {
        creativeService.rejectProofByToken(token, req);
        return ResponseEntity.ok(ApiResponse.success(
                "Feedback submitted. Your designer has been notified.", null));
    }

    @PostMapping("/approve/{token}/comments")
    @Operation(summary = "PUBLIC — Client adds comment on proof")
    public ResponseEntity<ApiResponse<Void>> addClientComment(
            @PathVariable String token,
            @Valid @RequestBody AddCommentRequest req) {
        creativeService.addClientComment(token, req);
        return ResponseEntity.ok(ApiResponse.success("Comment added", null));
    }

    // ── PUBLIC delivery endpoints (no auth: the 64-character token in the link is the key) ──
    // They sit under /approve/ so the existing permitAll rule covers them. Limited per client address.

    @GetMapping("/approve/delivery/{token}")
    @Operation(summary = "PUBLIC — View a delivery package by link")
    public ResponseEntity<ApiResponse<PublicDeliveryResponse>> viewDelivery(@PathVariable String token, HttpServletRequest httpRequest) {
        limitDelivery(httpRequest);
        return ResponseEntity.ok(ApiResponse.success(deliveryService.view(token)));
    }

    @GetMapping("/approve/delivery/{token}/files/{itemId}")
    @Operation(summary = "PUBLIC — Download one file of a delivery package")
    public ResponseEntity<byte[]> downloadDelivery(@PathVariable String token, @PathVariable UUID itemId, HttpServletRequest httpRequest) {
        limitDelivery(httpRequest);
        return fileResponse(deliveryService.download(token, itemId));
    }

    // ── PUBLIC client portal (no auth: the 64-character token in the link is the key) ──

    @GetMapping("/approve/portal/{token}")
    @Operation(summary = "PUBLIC — A job's client page: progress, proofs, deliveries, quote total and invoice status")
    public ResponseEntity<ApiResponse<PublicPortalResponse>> viewPortal(@PathVariable String token, HttpServletRequest httpRequest) {
        limitDelivery(httpRequest);
        return ResponseEntity.ok(ApiResponse.success(portalService.view(token)));
    }

    @GetMapping("/approve/portal/{token}/proofs/{proofId}/file")
    @Operation(summary = "PUBLIC — A proof's file, from the client page")
    public ResponseEntity<byte[]> portalProofFile(@PathVariable String token, @PathVariable UUID proofId, HttpServletRequest httpRequest) {
        limitDelivery(httpRequest);
        return fileResponse(portalService.proofFile(token, proofId));
    }

    @PostMapping("/approve/portal/{token}/proofs/{proofId}/approve")
    @Operation(summary = "PUBLIC — Approve a proof from the client page (only when the company switched this on)")
    public ResponseEntity<ApiResponse<Void>> portalApprove(@PathVariable String token, @PathVariable UUID proofId, @Valid @RequestBody PortalActionRequest req, HttpServletRequest httpRequest) {
        limitDelivery(httpRequest);
        portalService.approve(token, proofId, req, getClientIp(httpRequest));
        return ResponseEntity.ok(ApiResponse.success("Proof approved. Thank you!", null));
    }

    @PostMapping("/approve/portal/{token}/proofs/{proofId}/request-changes")
    @Operation(summary = "PUBLIC — Ask for changes to a proof from the client page (only when the company switched this on)")
    public ResponseEntity<ApiResponse<Void>> portalRequestChanges(@PathVariable String token, @PathVariable UUID proofId, @Valid @RequestBody PortalActionRequest req, HttpServletRequest httpRequest) {
        limitDelivery(httpRequest);
        portalService.requestChanges(token, proofId, req);
        return ResponseEntity.ok(ApiResponse.success("Feedback submitted. Your studio has been notified.", null));
    }

    private void limitDelivery(HttpServletRequest req) {
        if (!rateLimiter.tryConsume("creative:delivery:" + getClientIp(req), 120, 60_000)) {
            throw new za.co.handyflow.platform.shared.HandyFlowException("Too many requests. Please try again in a minute.",
                    org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private String getClientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        return forwarded != null ? forwarded.split(",")[0].trim() : req.getRemoteAddr();
    }

    private String fetchUserName(UUID userId) {
        // Resolved from DB — returns "First Last" or "Team Member"
        return "Team Member"; // placeholder — wire to UserRepository if needed
    }
}
