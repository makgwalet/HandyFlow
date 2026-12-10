package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.ChecklistService;
import za.co.handyflow.platform.auditpractice.application.internal.ChecklistService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Going-concern and subsequent-events checklists of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/checklists")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Checklists")
public class ChecklistController {

    public record ReasonBody(String reason) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final ChecklistService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Item>>> list(@PathVariable UUID id) { return ok(service.list(tenant(), id)); }

    @GetMapping("/{iid}/history") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Event>>> history(@PathVariable UUID id, @PathVariable UUID iid) { return ok(service.history(tenant(), id, iid)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Item>>> add(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Item added", service.add(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{iid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Item>>> edit(@PathVariable UUID id, @PathVariable UUID iid, @RequestBody Body b) { return ok(service.edit(tenant(), id, iid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/{iid}/resolve") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Item>>> resolve(@PathVariable UUID id, @PathVariable UUID iid, @RequestBody ResolveBody b) { return ok(service.resolve(tenant(), id, iid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/{iid}/reopen") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Item>>> reopen(@PathVariable UUID id, @PathVariable UUID iid, @RequestBody ReasonBody b) { return ok(service.reopen(tenant(), id, iid, b.reason(), TenantContext.getCurrentUserId())); }
}
