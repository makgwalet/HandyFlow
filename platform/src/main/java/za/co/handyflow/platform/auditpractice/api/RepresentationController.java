package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.RepresentationService;
import za.co.handyflow.platform.auditpractice.application.internal.RepresentationService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Management representation letters of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/representations")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Representation letters")
public class RepresentationController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final RepresentationService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Rep>>> list(@PathVariable UUID id) { return ok(service.list(tenant(), id)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Rep>>> create(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Letter drafted", service.create(tenant(), id, b.body(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{rid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Rep>>> edit(@PathVariable UUID id, @PathVariable UUID rid, @RequestBody Body b) { return ok(service.edit(tenant(), id, rid, b.body())); }

    @DeleteMapping("/{rid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Rep>>> remove(@PathVariable UUID id, @PathVariable UUID rid) { return ok(service.remove(tenant(), id, rid)); }

    @PostMapping("/{rid}/request") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Rep>>> request(@PathVariable UUID id, @PathVariable UUID rid, @RequestBody RequestedBody b) { return ok(service.request(tenant(), id, rid, b.requestedOn(), TenantContext.getCurrentUserId())); }

    @PostMapping("/{rid}/received") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Rep>>> received(@PathVariable UUID id, @PathVariable UUID rid, @RequestBody ReceivedBody b) { return ok(service.received(tenant(), id, rid, b)); }

    @PostMapping("/{rid}/declined") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Rep>>> declined(@PathVariable UUID id, @PathVariable UUID rid, @RequestBody DeclinedBody b) { return ok(service.declined(tenant(), id, rid, b.reason())); }
}
