package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.AccessLogService;
import za.co.handyflow.platform.auditpractice.application.internal.WorkpaperService;
import za.co.handyflow.platform.auditpractice.application.internal.WorkpaperService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Workpapers of an engagement, with sign-off, lock and review notes. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/workpapers")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Workpapers")
public class WorkpaperController {

    public record NoteBody(String note) {}
    public record ResponseBody(String response) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final WorkpaperService service;
    private final AccessLogService accessLog;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Row>>> list(@PathVariable UUID id) { return ok(service.list(tenant(), id)); }

    @GetMapping("/{wid}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Detail>> detail(@PathVariable UUID id, @PathVariable UUID wid) {
        Detail d = service.detail(tenant(), id, wid);
        accessLog.recordView(tenant(), TenantContext.getCurrentUserId(), id, wid);
        return ok(d);
    }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> create(@PathVariable UUID id, @RequestBody NewBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Workpaper started", service.create(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{wid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> edit(@PathVariable UUID id, @PathVariable UUID wid, @RequestBody EditBody b) { return ok(service.edit(tenant(), id, wid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/{wid}/status") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> move(@PathVariable UUID id, @PathVariable UUID wid, @RequestBody MoveBody b) { return ok(service.move(tenant(), id, wid, b, TenantContext.getCurrentUserId())); }

    @DeleteMapping("/{wid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Row>>> remove(@PathVariable UUID id, @PathVariable UUID wid) { return ok(service.remove(tenant(), id, wid)); }

    @PostMapping("/{wid}/notes") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> raise(@PathVariable UUID id, @PathVariable UUID wid, @RequestBody NoteBody b) { return ok(service.raise(tenant(), id, wid, b.note(), TenantContext.getCurrentUserId())); }

    @PostMapping("/{wid}/notes/{noteId}/respond") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> respond(@PathVariable UUID id, @PathVariable UUID wid, @PathVariable UUID noteId, @RequestBody ResponseBody b) {
        return ok(service.respond(tenant(), id, wid, noteId, b.response(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{wid}/notes/{noteId}/clear") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> clear(@PathVariable UUID id, @PathVariable UUID wid, @PathVariable UUID noteId) { return ok(service.clear(tenant(), id, wid, noteId, TenantContext.getCurrentUserId())); }
}
