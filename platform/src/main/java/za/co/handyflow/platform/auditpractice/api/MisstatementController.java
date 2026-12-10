package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.MisstatementService;
import za.co.handyflow.platform.auditpractice.application.internal.MisstatementService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The misstatement register of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/misstatements")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Misstatements")
public class MisstatementController {

    public record ReasonBody(String reason) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final MisstatementService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id)); }

    @GetMapping("/{mid}/history") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Event>>> history(@PathVariable UUID id, @PathVariable UUID mid) { return ok(service.history(tenant(), id, mid)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> create(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Misstatement recorded", service.create(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{mid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> edit(@PathVariable UUID id, @PathVariable UUID mid, @RequestBody Body b) { return ok(service.edit(tenant(), id, mid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/{mid}/resolve") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> resolve(@PathVariable UUID id, @PathVariable UUID mid, @RequestBody ResolveBody b) { return ok(service.resolve(tenant(), id, mid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/{mid}/reopen") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> reopen(@PathVariable UUID id, @PathVariable UUID mid, @RequestBody ReasonBody b) { return ok(service.reopen(tenant(), id, mid, b.reason(), TenantContext.getCurrentUserId())); }
}
