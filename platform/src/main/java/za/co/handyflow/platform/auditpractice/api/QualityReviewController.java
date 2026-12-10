package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.QualityReviewService;
import za.co.handyflow.platform.auditpractice.application.internal.QualityReviewService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The engagement quality review. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/quality-review")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Quality review")
public class QualityReviewController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final QualityReviewService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static UUID me() { return TenantContext.getCurrentUserId(); }
    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id, me())); }

    @PostMapping("/points") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> raise(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Point raised", service.raise(tenant(), id, b.text(), me())));
    }

    @PostMapping("/points/{pid}/answer") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> answer(@PathVariable UUID id, @PathVariable UUID pid, @RequestBody Body b) { return ok(service.answer(tenant(), id, pid, b.text(), me())); }

    @PostMapping("/points/{pid}/clear") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> clear(@PathVariable UUID id, @PathVariable UUID pid) { return ok(service.clear(tenant(), id, pid, me())); }

    @PostMapping("/points/{pid}/send-back") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> sendBack(@PathVariable UUID id, @PathVariable UUID pid) { return ok(service.sendBack(tenant(), id, pid, me())); }

    @PostMapping("/sign-off") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> signOff(@PathVariable UUID id, @RequestBody Body b) { return ok(service.signOff(tenant(), id, b.text(), me())); }
}
