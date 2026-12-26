package za.co.handyflow.platform.admin.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.admin.application.internal.PlatformInboxService;
import za.co.handyflow.platform.admin.dto.PlatformInboxDtos.*;
import za.co.handyflow.platform.desk.DeskPlatformFacade;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * HandyFlow support staff working INTERNAL tickets across companies. Platform administration only: the route sits under the
 * admin prefix, so company users' tokens never reach it, and the service re-checks the admin's own role and inbox grant.
 */
@RestController
@RequestMapping("/api/v1/admin/inbox")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ADMIN_INBOX_USE')")
@Tag(name = "Platform Inbox", description = "HandyFlow support inbox for INTERNAL Desk tickets — platform staff only")
public class PlatformInboxController {

    private final PlatformInboxService inbox;

    @GetMapping("/tickets")
    @Operation(summary = "Search INTERNAL tickets across companies by company, status, priority, age, assignment and text")
    public ResponseEntity<ApiResponse<InboxPage>> list(
            @RequestParam(required = false) String tenant, @RequestParam(required = false) String status,
            @RequestParam(required = false) String priority, @RequestParam(required = false) Integer minAgeDays,
            @RequestParam(required = false) String q, @RequestParam(required = false) String assigned,
            @RequestParam(required = false) Boolean escalated,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size, HttpServletRequest http) {
        return ResponseEntity.ok(ApiResponse.success(inbox.list(adminId(), email(), ip(http), tenant, status, priority, minAgeDays, q, assigned,
                escalated, page, size)));
    }

    @GetMapping("/tickets/{id}")
    @Operation(summary = "One ticket with the company's support context, HandyFlow's own state and notes")
    public ResponseEntity<ApiResponse<InboxDetail>> detail(@PathVariable UUID id, HttpServletRequest http) {
        return ResponseEntity.ok(ApiResponse.success(inbox.detail(adminId(), email(), ip(http), id)));
    }

    @PostMapping("/tickets/{id}/reply")
    @Operation(summary = "Reply to the company's public thread as HandyFlow support")
    public ResponseEntity<ApiResponse<Void>> reply(@PathVariable UUID id, @RequestBody ReplyRequest req, HttpServletRequest http) {
        inbox.reply(adminId(), email(), ip(http), id, req == null ? null : req.message());
        return ResponseEntity.ok(ApiResponse.success("Reply sent", null));
    }

    @PostMapping("/tickets/{id}/resolve")
    @Operation(summary = "Resolve the ticket and tell the company")
    public ResponseEntity<ApiResponse<Void>> resolve(@PathVariable UUID id, HttpServletRequest http) {
        inbox.resolve(adminId(), email(), ip(http), id);
        return ResponseEntity.ok(ApiResponse.success("Ticket resolved", null));
    }

    @PostMapping("/tickets/{id}/assign")
    @Operation(summary = "Assign the ticket to a HandyFlow support person (kept on the platform side, invisible to the company)")
    public ResponseEntity<ApiResponse<Void>> assign(@PathVariable UUID id, @RequestBody AssignRequest req, HttpServletRequest http) {
        if (req == null || req.assignToAdminId() == null) throw new HandyFlowException("assignToAdminId is required", HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        inbox.assign(adminId(), email(), ip(http), id, req.assignToAdminId());
        return ResponseEntity.ok(ApiResponse.success("Ticket assigned", null));
    }

    @PostMapping("/tickets/{id}/escalate")
    @Operation(summary = "Escalate to TIER2 or ENGINEERING with a reason")
    public ResponseEntity<ApiResponse<Void>> escalate(@PathVariable UUID id, @RequestBody EscalateRequest req, HttpServletRequest http) {
        inbox.escalate(adminId(), email(), ip(http), id, req == null ? null : req.level(), req == null ? null : req.reason());
        return ResponseEntity.ok(ApiResponse.success("Ticket escalated", null));
    }

    @PostMapping("/tickets/{id}/notes")
    @Operation(summary = "Add a note to HandyFlow's internal conversation (never shown to the company)")
    public ResponseEntity<ApiResponse<Void>> note(@PathVariable UUID id, @RequestBody NoteRequest req, HttpServletRequest http) {
        inbox.addNote(adminId(), email(), ip(http), id, req == null ? null : req.note());
        return ResponseEntity.ok(ApiResponse.success("Note added", null));
    }

    @PostMapping("/tickets/{id}/attachments/{attachmentId}/download")
    @Operation(summary = "Open a company's attached file: needs the file permission and a written reason, and is logged")
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID attachmentId, @RequestBody DownloadRequest req,
                                           HttpServletRequest http) {
        DeskPlatformFacade.FileContent f = inbox.downloadFile(adminId(), email(), ip(http), id, attachmentId, req == null ? null : req.reason());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(f.name(), StandardCharsets.UTF_8).replace("+", "%20"))
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(f.data());
    }

    @GetMapping("/tickets/{id}/access-log")
    @Operation(summary = "Every platform-staff interaction with this ticket")
    public ResponseEntity<ApiResponse<List<AccessEntry>>> accessLog(@PathVariable UUID id, HttpServletRequest http) {
        return ResponseEntity.ok(ApiResponse.success(inbox.accessLog(adminId(), email(), ip(http), id)));
    }

    @GetMapping("/staff")
    @Operation(summary = "Support staff who can take tickets")
    public ResponseEntity<ApiResponse<List<Staff>>> staff(HttpServletRequest http) {
        return ResponseEntity.ok(ApiResponse.success(inbox.staff(adminId(), email(), ip(http))));
    }

    @GetMapping("/grants")
    @Operation(summary = "Who has inbox access (superadmin only)")
    public ResponseEntity<ApiResponse<List<GrantRow>>> grants(HttpServletRequest http) {
        return ResponseEntity.ok(ApiResponse.success(inbox.grants(adminId(), email(), ip(http))));
    }

    @PutMapping("/grants/{adminUserId}")
    @Operation(summary = "Give a support person inbox access, with or without permission to open company files (superadmin only)")
    public ResponseEntity<ApiResponse<Void>> grant(@PathVariable UUID adminUserId, @RequestBody(required = false) GrantRequest req, HttpServletRequest http) {
        inbox.grant(adminId(), email(), ip(http), adminUserId, req != null && Boolean.TRUE.equals(req.canViewAttachments()));
        return ResponseEntity.ok(ApiResponse.success("Access updated", null));
    }

    @DeleteMapping("/grants/{adminUserId}")
    @Operation(summary = "Remove a support person's inbox access (superadmin only)")
    public ResponseEntity<ApiResponse<Void>> revoke(@PathVariable UUID adminUserId, HttpServletRequest http) {
        inbox.revoke(adminId(), email(), ip(http), adminUserId);
        return ResponseEntity.ok(ApiResponse.success("Access removed", null));
    }

    // ── Who is calling ────────────────────────────────────────────────────────

    /** Unlike the older admin helpers, no fallback identity: an unidentified caller is refused. */
    private UUID adminId() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        try {
            if (auth != null && auth.getPrincipal() != null) return UUID.fromString(auth.getPrincipal().toString());
        } catch (IllegalArgumentException ignored) { /* falls through */ }
        throw new HandyFlowException("Not signed in as platform staff", HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
    }

    @SuppressWarnings("unchecked")
    private String email() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof Map) {
            Object e = ((Map<String, Object>) auth.getDetails()).get("email");
            if (e != null && !e.toString().isBlank()) return e.toString();
        }
        return "unknown-admin";
    }

    private String ip(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        return forwarded != null ? forwarded.split(",")[0].trim() : req.getRemoteAddr();
    }
}
