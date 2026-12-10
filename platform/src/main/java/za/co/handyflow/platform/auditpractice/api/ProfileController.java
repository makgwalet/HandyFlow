package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.ProfileService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Client and engagement profile: public-interest flag, reporting framework, year-end, first year, previous auditor. */
@RestController("auditPracticeProfileController")
@RequestMapping("/api/v1/audit-practice")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Profile")
public class ProfileController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final ProfileService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    @GetMapping("/clients/{id}/profile") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<ProfileService.ClientProfile>> client(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.client(tenant(), id)));
    }

    @PutMapping("/clients/{id}/profile") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ProfileService.ClientProfile>> saveClient(@PathVariable UUID id, @RequestBody ProfileService.ClientBody b) {
        return ResponseEntity.ok(ApiResponse.success("Saved", service.saveClient(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/engagements/{id}/profile") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<ProfileService.EngagementProfile>> engagement(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.engagement(tenant(), id)));
    }

    @PutMapping("/engagements/{id}/profile") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ProfileService.EngagementProfile>> saveEngagement(@PathVariable UUID id, @RequestBody ProfileService.EngagementBody b) {
        return ResponseEntity.ok(ApiResponse.success("Saved", service.saveEngagement(tenant(), id, b, TenantContext.getCurrentUserId())));
    }
}
