package za.co.handyflow.platform.desk.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.desk.application.internal.DeskAttachmentService;
import za.co.handyflow.platform.desk.application.internal.DeskCatalogueService;
import za.co.handyflow.platform.desk.application.internal.DeskKbService;
import za.co.handyflow.platform.desk.application.internal.DeskService;
import za.co.handyflow.platform.desk.domain.model.DeskSlaPolicy;
import za.co.handyflow.platform.desk.dto.*;
import za.co.handyflow.platform.desk.dto.DeskAccessDtos.*;
import za.co.handyflow.platform.desk.dto.DeskCsatDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Fixes applied:
 * 1. Removed JdbcTemplate injection — JdbcTemplate is a service-layer concern,
 *    not a controller concern. Moved resolveTenantBySlug into DeskService.
 * 2. updateStatus used @PatchMapping — replaced with @PostMapping to avoid CORS
 *    preflight failures on browsers that block PATCH.
 * 3. addComment: fetchCurrentUserName() hardcoded "Support Agent".
 *    Now delegates to TenantContext.getCurrentUserId() and lets DeskService
 *    look up the actual name from the users table.
 * 4. getSlaPolocies (typo in original) — kept as-is in service, fixed endpoint name here.
 * 5. Comments endpoint: original had /tickets/{id}/comments returning List but
 *    the frontend called it expecting comments inside the TicketResponse.
 *    The service already returns TicketResponse with embedded comments when
 *    includeComments=true. Controller now returns TicketResponse consistently.
 */
@RestController
@RequestMapping("/api/v1/desk")
@RequiredArgsConstructor
@Tag(name = "Desk Support", description = "Support ticket system — internal and customer helpdesk")
public class DeskController {

    private final DeskService deskService;
    private final za.co.handyflow.platform.desk.application.internal.DeskAccessService accessService;
    private final DeskCatalogueService catalogueService;
    private final DeskAttachmentService attachmentService;
    private final DeskKbService kbService;
    private final za.co.handyflow.platform.desk.application.internal.DeskCsatService csatService;
    private final za.co.handyflow.platform.desk.application.internal.DeskInboundEmailService inboundEmailService;
    private final za.co.handyflow.platform.usage.DeskUsageFacade usage;

    // ── Summary ───────────────────────────────────────────────────────────────

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Desk dashboard — ticket counts by status, SLA breaches")
    public ResponseEntity<ApiResponse<DeskSummaryResponse>> getSummary() {
        return ResponseEntity.ok(ApiResponse.success(
                deskService.getSummary(TenantContext.getTenantIdAsObject())));
    }

    // ── Plan and usage ────────────────────────────────────────────────────────

    @GetMapping("/usage")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "What this company has used against its Desk tier (agents, tickets, storage, articles), and which tier features it has")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.usage.DeskUsageFacade.Snapshot>> usage() {
        return ResponseEntity.ok(ApiResponse.success(usage.snapshot(TenantContext.getTenantIdAsObject())));
    }

    // ── Teams and confidential tickets ────────────────────────────────────────

    @GetMapping("/teams")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Teams (queues) and their members")
    public ResponseEntity<ApiResponse<List<TeamDto>>> teams() {
        return ResponseEntity.ok(ApiResponse.success(accessService.listTeams(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/teams")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Create a team")
    public ResponseEntity<ApiResponse<TeamDto>> createTeam(@Valid @RequestBody SaveTeamRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Team created", accessService.saveTeam(TenantContext.getTenantIdAsObject(), null, req)));
    }

    @PutMapping("/teams/{id}")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Change a team's name, switch it on or off, and replace its members")
    public ResponseEntity<ApiResponse<TeamDto>> updateTeam(@PathVariable UUID id, @Valid @RequestBody SaveTeamRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Team saved", accessService.saveTeam(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/tickets/{id}/team")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Put a ticket in a team (null takes it out)")
    public ResponseEntity<ApiResponse<Void>> setTicketTeam(@PathVariable UUID id, @RequestBody SetTeamRequest req) {
        accessService.setTicketTeam(TenantContext.getTenantIdAsObject(), id, req.teamId());
        return ResponseEntity.ok(ApiResponse.success("Team updated", null));
    }

    @GetMapping("/tickets/{id}/restriction")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Whether a ticket is confidential, who is on its access list, and whether you may change it")
    public ResponseEntity<ApiResponse<RestrictionDto>> restriction(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(accessService.getRestriction(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/tickets/{id}/restriction")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Mark a ticket confidential (HR, PAYROLL, LEGAL, OTHER) with an access list, or lift that")
    public ResponseEntity<ApiResponse<RestrictionDto>> setRestriction(@PathVariable UUID id, @RequestBody RestrictionRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Saved", accessService.setRestriction(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/tickets/{id}/access-log")
    @PreAuthorize("hasAuthority('DESK_CONFIDENTIAL')")
    @Operation(summary = "Who opened or downloaded from a confidential ticket")
    public ResponseEntity<ApiResponse<List<AccessLogEntry>>> accessLog(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(accessService.accessLog(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Tickets ───────────────────────────────────────────────────────────────

    @GetMapping("/tickets")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "List tickets — filter by status, channel (INTERNAL|HELPDESK), priority, type")
    public ResponseEntity<ApiResponse<Page<TicketResponse>>> getTickets(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String type,
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                deskService.getTickets(TenantContext.getTenantIdAsObject(),
                        status, channel, priority, type, pageable)));
    }

    @GetMapping("/tickets/{id}")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Get ticket detail with full comment thread")
    public ResponseEntity<ApiResponse<TicketResponse>> getTicket(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                deskService.getTicket(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/tickets")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Create a support ticket")
    public ResponseEntity<ApiResponse<TicketResponse>> createTicket(
            @Valid @RequestBody CreateTicketRequest req) {
        usage.requireTicketCapacity(TenantContext.getTenantIdAsObject());
        return ResponseEntity.status(201).body(ApiResponse.success("Ticket created",
                deskService.createTicket(TenantContext.getTenantIdAsObject(),
                        TenantContext.getCurrentUserId(), req)));
    }

    @PutMapping("/tickets/{id}")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Update ticket details")
    public ResponseEntity<ApiResponse<TicketResponse>> updateTicket(
            @PathVariable UUID id,
            @RequestBody UpdateTicketRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Ticket updated",
                deskService.updateTicket(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/tickets/{id}/assign/{userId}")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Assign ticket to a team member")
    public ResponseEntity<ApiResponse<TicketResponse>> assignTicket(
            @PathVariable UUID id,
            @PathVariable UUID userId) {
        return ResponseEntity.ok(ApiResponse.success("Ticket assigned",
                deskService.assignTicket(TenantContext.getTenantIdAsObject(), id, userId)));
    }

    // FIX: was @PatchMapping — browsers block PATCH in cross-origin requests.
    // The service already uses action strings (START, RESOLVE, etc.) so the
    // HTTP method semantics were wrong anyway. POST /action/{action} is correct.
    @PostMapping("/tickets/{id}/action/{action}")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Update ticket status — action: START | WAIT_CUSTOMER | WAIT_THIRD_PARTY | RESOLVE | CLOSE | REOPEN")
    public ResponseEntity<ApiResponse<TicketResponse>> updateStatus(
            @PathVariable UUID id,
            @PathVariable String action) {
        return ResponseEntity.ok(ApiResponse.success("Status updated",
                deskService.updateStatus(TenantContext.getTenantIdAsObject(), id, action)));
    }

    // FIX: returns TicketResponse (with embedded comments) not bare List.
    // The original returned a TicketResponse but the frontend was calling
    // a separate /comments endpoint that didn't exist — comments are embedded
    // in the TicketResponse when includeComments=true (the getTicket endpoint).
    @PostMapping("/tickets/{id}/comments")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Add a comment or internal note to a ticket")
    public ResponseEntity<ApiResponse<TicketResponse>> addComment(
            @PathVariable UUID id,
            @Valid @RequestBody DeskAddCommentRequest req) {
        // FIX: was hardcoded "Support Agent". Now resolves actual user name.
        return ResponseEntity.ok(ApiResponse.success("Comment added",
                deskService.addComment(TenantContext.getTenantIdAsObject(),
                        id, req, TenantContext.getCurrentUserId())));
    }

    // ── Customer satisfaction ─────────────────────────────────────────────────

    @GetMapping("/csat")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Customer satisfaction over the last 30 days, for the tickets you can see")
    public ResponseEntity<ApiResponse<DeskCsatDtos.CsatSummary>> csat() {
        return ResponseEntity.ok(ApiResponse.success(csatService.summary(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/tickets/{id}/csat")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "The customer's rating of one ticket, if any")
    public ResponseEntity<ApiResponse<DeskCsatDtos.TicketRating>> ticketCsat(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(csatService.forStaff(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Categories ────────────────────────────────────────────────────────────

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "List ticket categories")
    public ResponseEntity<ApiResponse<List<DeskCategoryResponse>>> getCategories() {
        return ResponseEntity.ok(ApiResponse.success(
                deskService.getCategories(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/categories")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Create a ticket category")
    public ResponseEntity<ApiResponse<DeskCategoryResponse>> createCategory(
            @Valid @RequestBody CreateCategoryRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Category created",
                deskService.createCategory(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/categories/all")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Every category, including switched-off ones, with how many tickets use each")
    public ResponseEntity<ApiResponse<List<DeskCategoryAdminResponse>>> getAllCategories() {
        return ResponseEntity.ok(ApiResponse.success(deskService.getAllCategories(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Rename, recolour, reorder or switch off a ticket category")
    public ResponseEntity<ApiResponse<DeskCategoryAdminResponse>> updateCategory(@PathVariable UUID id, @RequestBody UpdateCategoryRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Category saved", deskService.updateCategory(TenantContext.getTenantIdAsObject(), id, req)));
    }

    // ── SLA policies ──────────────────────────────────────────────────────────

    @GetMapping("/sla")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Get SLA policies per priority level")
    public ResponseEntity<ApiResponse<List<DeskSlaPolicy>>> getSla() {
        return ResponseEntity.ok(ApiResponse.success(
                deskService.getSlaPolocies(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/sla")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Update SLA policies — send all 4 priority levels")
    public ResponseEntity<ApiResponse<Void>> updateSla(
            @Valid @RequestBody List<UpdateSlaPolicyRequest> policies) {
        deskService.updateSlaPolicies(TenantContext.getTenantIdAsObject(), policies);
        return ResponseEntity.ok(ApiResponse.success("SLA policies updated", null));
    }

    // ── Phase 1a: profile, classification, priority matrix ────────────────────

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Desk operating profile and the ticket types it offers")
    public ResponseEntity<ApiResponse<DeskSettingsResponse>> getSettings() {
        return ResponseEntity.ok(ApiResponse.success(deskService.getSettings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Set the Desk operating profile (BUSINESS_HELPDESK or IT_ESM)")
    public ResponseEntity<ApiResponse<DeskSettingsResponse>> updateSettings(
            @Valid @RequestBody UpdateDeskSettingsRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Desk profile updated",
                deskService.updateSettings(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/priority-matrix")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Impact x urgency to priority grid")
    public ResponseEntity<ApiResponse<List<PriorityMatrixCell>>> getPriorityMatrix() {
        return ResponseEntity.ok(ApiResponse.success(deskService.getPriorityMatrix(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/priority-matrix")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Change cells of the priority grid")
    public ResponseEntity<ApiResponse<List<PriorityMatrixCell>>> updatePriorityMatrix(
            @Valid @RequestBody List<@Valid PriorityMatrixCell> cells) {
        return ResponseEntity.ok(ApiResponse.success("Priority matrix updated",
                deskService.updatePriorityMatrix(TenantContext.getTenantIdAsObject(), cells)));
    }

    @GetMapping("/escalation-rules")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "SLA warning rules (percent of time used, who is told)")
    public ResponseEntity<ApiResponse<List<EscalationRuleDto>>> getEscalationRules() {
        return ResponseEntity.ok(ApiResponse.success(deskService.getEscalationRules(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/escalation-rules")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Replace the SLA warning rules (empty list turns warnings off)")
    public ResponseEntity<ApiResponse<List<EscalationRuleDto>>> updateEscalationRules(@RequestBody List<EscalationRuleDto> rules) {
        return ResponseEntity.ok(ApiResponse.success("Warning rules saved",
                deskService.updateEscalationRules(TenantContext.getTenantIdAsObject(), rules)));
    }

    @GetMapping("/tickets/{id}/sla-events")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "SLA warnings and breaches recorded for a ticket")
    public ResponseEntity<ApiResponse<List<SlaEventDto>>> getSlaEvents(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(deskService.getSlaEvents(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/calendar")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Business calendar used for SLA clocks")
    public ResponseEntity<ApiResponse<BusinessCalendarDto>> getCalendar() {
        return ResponseEntity.ok(ApiResponse.success(deskService.getBusinessCalendar(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/calendar")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Save the business calendar (working hours, days, holidays, time zone, on/off)")
    public ResponseEntity<ApiResponse<BusinessCalendarDto>> updateCalendar(@RequestBody BusinessCalendarDto req) {
        return ResponseEntity.ok(ApiResponse.success("Calendar saved",
                deskService.updateBusinessCalendar(TenantContext.getTenantIdAsObject(), req)));
    }

    @PostMapping("/tickets/{id}/classify")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Set ticket type, impact, urgency and priority (an override needs a reason)")
    public ResponseEntity<ApiResponse<TicketResponse>> classifyTicket(
            @PathVariable UUID id, @Valid @RequestBody ClassifyTicketRequest req) {
        return ResponseEntity.ok(ApiResponse.success(
                deskService.classifyTicket(TenantContext.getTenantIdAsObject(), id, req)));
    }

    // ── Service catalogue and approvals ───────────────────────────────────────

    private static boolean isDeskAdmin(org.springframework.security.core.Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "DESK_ADMIN".equals(a.getAuthority()));
    }

    @GetMapping("/catalogue")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Service catalogue items (staff view; includeInactive shows retired items)")
    public ResponseEntity<ApiResponse<List<CatalogueItemDto>>> listCatalogue(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return ResponseEntity.ok(ApiResponse.success(
                catalogueService.listItems(TenantContext.getTenantIdAsObject(), includeInactive)));
    }

    @PostMapping("/catalogue")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Add a service catalogue item")
    public ResponseEntity<ApiResponse<CatalogueItemDto>> createCatalogueItem(@Valid @RequestBody CatalogueItemRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Item added",
                catalogueService.saveItem(TenantContext.getTenantIdAsObject(), null, req)));
    }

    @PutMapping("/catalogue/{id}")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    @Operation(summary = "Change a service catalogue item (set active=false to retire it)")
    public ResponseEntity<ApiResponse<CatalogueItemDto>> updateCatalogueItem(
            @PathVariable UUID id, @Valid @RequestBody CatalogueItemRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Item saved",
                catalogueService.saveItem(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/catalogue/{id}/request")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Raise a request from a catalogue item on someone's behalf")
    public ResponseEntity<ApiResponse<TicketResponse>> requestFromCatalogue(
            @PathVariable UUID id, @Valid @RequestBody CatalogueRequestBody req) {
        usage.requireTicketCapacity(TenantContext.getTenantIdAsObject());
        return ResponseEntity.status(201).body(ApiResponse.success("Request raised",
                catalogueService.requestAsStaff(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), id, req)));
    }

    @GetMapping("/approvals")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Requests waiting for my approval (a Desk administrator sees all)")
    public ResponseEntity<ApiResponse<List<ApprovalQueueItem>>> approvalQueue(org.springframework.security.core.Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(catalogueService.approvalQueue(
                TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), isDeskAdmin(auth))));
    }

    @PostMapping("/tickets/{id}/approval")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Approve or decline a request waiting for approval (a decline needs a reason)")
    public ResponseEntity<ApiResponse<TicketResponse>> decideApproval(
            @PathVariable UUID id, @Valid @RequestBody ApprovalDecisionRequest req,
            org.springframework.security.core.Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(catalogueService.decide(
                TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), isDeskAdmin(auth), req)));
    }

    // ── Attachments ───────────────────────────────────────────────────────────

    private static ResponseEntity<byte[]> fileResponse(AttachmentFile f) {
        return ResponseEntity.ok()
                .header("Content-Disposition", org.springframework.http.ContentDisposition.attachment()
                        .filename(f.fileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .contentType(org.springframework.http.MediaType.parseMediaType(f.contentType()))
                .body(f.bytes());
    }

    @GetMapping("/tickets/{id}/attachments")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Files attached to a ticket")
    public ResponseEntity<ApiResponse<List<AttachmentDto>>> listAttachments(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(attachmentService.list(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping(value = "/tickets/{id}/attachments", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Attach a file to a ticket (checked and virus-scanned; shared=true lets the customer see it)")
    public ResponseEntity<ApiResponse<AttachmentDto>> uploadAttachment(
            @PathVariable UUID id,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            @RequestParam(defaultValue = "false") boolean shared) {
        usage.requireStorageCapacity(TenantContext.getTenantIdAsObject(), file.getSize());
        return ResponseEntity.status(201).body(ApiResponse.success("File attached",
                attachmentService.uploadAsStaff(TenantContext.getTenantIdAsObject(), id, file,
                        deskService.currentUserName(TenantContext.getCurrentUserId()), shared)));
    }

    @GetMapping("/attachments/{attachmentId}/download")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Download a ticket attachment")
    public ResponseEntity<byte[]> downloadAttachment(@PathVariable UUID attachmentId) {
        return fileResponse(attachmentService.download(TenantContext.getTenantIdAsObject(), attachmentId));
    }

    @PostMapping("/attachments/{attachmentId}/sharing")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Show or hide an attachment from the customer")
    public ResponseEntity<ApiResponse<Void>> shareAttachment(
            @PathVariable UUID attachmentId, @Valid @RequestBody ShareAttachmentRequest req) {
        attachmentService.setShared(TenantContext.getTenantIdAsObject(), attachmentId, Boolean.TRUE.equals(req.shared()));
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @DeleteMapping("/attachments/{attachmentId}")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Remove a ticket attachment")
    public ResponseEntity<ApiResponse<Void>> deleteAttachment(@PathVariable UUID attachmentId) {
        attachmentService.delete(TenantContext.getTenantIdAsObject(), attachmentId);
        return ResponseEntity.ok(ApiResponse.success("File removed", null));
    }

    // ── Knowledge base ────────────────────────────────────────────────────────

    @GetMapping("/kb")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Knowledge base articles (search with q, filter with status)")
    public ResponseEntity<ApiResponse<List<KbListItem>>> listKb(
            @RequestParam(required = false) String q, @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(kbService.list(TenantContext.getTenantIdAsObject(), q, status)));
    }

    @GetMapping("/kb/{id}")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "One knowledge base article")
    public ResponseEntity<ApiResponse<KbArticleDto>> getKb(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(kbService.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/kb")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Write a knowledge base article (starts as a draft)")
    public ResponseEntity<ApiResponse<KbArticleDto>> createKb(@Valid @RequestBody KbArticleRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Article saved",
                kbService.create(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), req)));
    }

    @PutMapping("/kb/{id}")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Change a knowledge base article")
    public ResponseEntity<ApiResponse<KbArticleDto>> updateKb(@PathVariable UUID id, @Valid @RequestBody KbArticleRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Article saved", kbService.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/kb/{id}/status")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Publish, archive or return an article to draft")
    public ResponseEntity<ApiResponse<KbArticleDto>> kbStatus(@PathVariable UUID id, @Valid @RequestBody KbStatusRequest req) {
        return ResponseEntity.ok(ApiResponse.success(kbService.setStatus(TenantContext.getTenantIdAsObject(), id, req.status())));
    }

    @GetMapping("/tickets/{id}/kb-suggestions")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "Published articles that look relevant to a ticket")
    public ResponseEntity<ApiResponse<List<KbListItem>>> kbSuggestions(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(kbService.suggestionsForTicket(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── PUBLIC endpoints — customer portal (no auth, token in URL) ────────────
    // SecurityConfig must have /api/v1/desk/portal/** in permitAll()

    @PostMapping("/portal/{tenantSlug}/tickets")
    @Operation(summary = "PUBLIC — Customer submits a support ticket via public portal")
    public ResponseEntity<ApiResponse<TicketResponse>> submitPublicTicket(
            @PathVariable String tenantSlug,
            @Valid @RequestBody CreateTicketRequest req) {
        // FIX: slug resolution moved into DeskService — controllers should not
        // hold JdbcTemplate. Service already has jdbc injected for other queries.
        return ResponseEntity.status(201).body(ApiResponse.success("Ticket submitted",
                deskService.createPublicTicketBySlug(tenantSlug, req)));
    }

    @GetMapping("/portal/tickets/{token}")
    @Operation(summary = "PUBLIC — Customer tracks their ticket by token")
    public ResponseEntity<ApiResponse<PublicTicketResponse>> trackTicket(
            @PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.success(
                deskService.getTicketByToken(token)));
    }

    @GetMapping("/portal/tickets/{token}/rating")
    @Operation(summary = "PUBLIC — The customer's rating of their resolved ticket, and whether they can rate it now")
    public ResponseEntity<ApiResponse<DeskCsatDtos.PortalRating>> portalRating(@PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.success(csatService.forCustomer(token)));
    }

    @PostMapping("/portal/tickets/{token}/rating")
    @Operation(summary = "PUBLIC — Customer rates how their ticket was handled (1 to 5, with an optional comment)")
    public ResponseEntity<ApiResponse<DeskCsatDtos.PortalRating>> rate(@PathVariable String token, @Valid @RequestBody DeskCsatDtos.RatingRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Thank you for your feedback", csatService.rate(token, req)));
    }

    /**
     * PUBLIC but not open: the mail provider must send the shared secret in X-Desk-Inbound-Secret. Switched off (404) until
     * handyflow.desk.inbound-email.secret and .domain are set.
     */
    @PostMapping("/portal/inbound-email")
    @Operation(summary = "Mail provider hands over an email reply to a ticket")
    public ResponseEntity<ApiResponse<DeskCsatDtos.InboundResult>> inboundEmail(
            @RequestHeader(value = "X-Desk-Inbound-Secret", required = false) String secret,
            @RequestBody DeskCsatDtos.InboundEmail body) {
        if (!inboundEmailService.enabled()) return ResponseEntity.notFound().build();
        if (!inboundEmailService.secretMatches(secret)) return ResponseEntity.status(401).build();
        return ResponseEntity.ok(ApiResponse.success(new DeskCsatDtos.InboundResult(inboundEmailService.receive(body))));
    }

    @PostMapping("/portal/tickets/{token}/comments")
    @Operation(summary = "PUBLIC — Customer replies to their ticket")
    public ResponseEntity<ApiResponse<PortalReplyResult>> customerReply(
            @PathVariable String token,
            @Valid @RequestBody DeskAddCommentRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Reply submitted", deskService.addCustomerComment(token, req)));
    }

    @GetMapping("/portal/{tenantSlug}/catalogue")
    @Operation(summary = "PUBLIC — Services a customer can request through the portal")
    public ResponseEntity<ApiResponse<List<PortalCatalogueItemDto>>> portalCatalogue(@PathVariable String tenantSlug) {
        return ResponseEntity.ok(ApiResponse.success(catalogueService.portalItems(tenantSlug)));
    }

    @PostMapping("/portal/{tenantSlug}/catalogue/{itemId}/request")
    @Operation(summary = "PUBLIC — Customer requests a catalogue item")
    public ResponseEntity<ApiResponse<PortalRequestReceipt>> portalRequest(
            @PathVariable String tenantSlug, @PathVariable UUID itemId, @Valid @RequestBody CatalogueRequestBody req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Request submitted",
                catalogueService.requestFromPortal(tenantSlug, itemId, req)));
    }

    @GetMapping("/portal/tickets/{token}/attachments")
    @Operation(summary = "PUBLIC — Files shared on a customer's ticket")
    public ResponseEntity<ApiResponse<List<PortalAttachmentDto>>> portalAttachments(@PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.success(attachmentService.listForCustomer(token)));
    }

    @PostMapping(value = "/portal/tickets/{token}/attachments", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "PUBLIC — Customer attaches a file to their ticket")
    public ResponseEntity<ApiResponse<PortalAttachmentDto>> portalUpload(
            @PathVariable String token, @RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        return ResponseEntity.status(201).body(ApiResponse.success("File attached", attachmentService.uploadAsCustomer(token, file)));
    }

    @GetMapping("/portal/tickets/{token}/attachments/{attachmentId}")
    @Operation(summary = "PUBLIC — Customer downloads a file shared on their ticket")
    public ResponseEntity<byte[]> portalDownload(@PathVariable String token, @PathVariable UUID attachmentId) {
        return fileResponse(attachmentService.downloadForCustomer(token, attachmentId));
    }

    @GetMapping("/portal/{tenantSlug}/kb")
    @Operation(summary = "PUBLIC — Search the company's public help articles")
    public ResponseEntity<ApiResponse<List<PortalKbItem>>> portalKb(
            @PathVariable String tenantSlug, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(ApiResponse.success(kbService.portalSearch(tenantSlug, q, limit)));
    }

    @GetMapping("/portal/{tenantSlug}/kb/{articleId}")
    @Operation(summary = "PUBLIC — Read one public help article")
    public ResponseEntity<ApiResponse<PortalKbArticle>> portalKbArticle(@PathVariable String tenantSlug, @PathVariable UUID articleId) {
        return ResponseEntity.ok(ApiResponse.success(kbService.portalRead(tenantSlug, articleId)));
    }

    @PostMapping("/portal/{tenantSlug}/kb/{articleId}/feedback")
    @Operation(summary = "PUBLIC — Say whether an article helped")
    public ResponseEntity<ApiResponse<Void>> portalKbFeedback(
            @PathVariable String tenantSlug, @PathVariable UUID articleId, @Valid @RequestBody KbFeedbackRequest req) {
        kbService.portalFeedback(tenantSlug, articleId, Boolean.TRUE.equals(req.helpful()));
        return ResponseEntity.ok(ApiResponse.success("Thank you", null));
    }
}
