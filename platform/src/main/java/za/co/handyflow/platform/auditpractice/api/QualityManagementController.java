package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.QualityManagementService;
import za.co.handyflow.platform.auditpractice.application.internal.QualityManagementService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The firm's quality management register. */
@RestController
@RequestMapping("/api/v1/audit-practice/quality")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Quality management")
public class QualityManagementController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final QualityManagementService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static UUID me() { return TenantContext.getCurrentUserId(); }
    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }
    private static <T> ResponseEntity<ApiResponse<T>> created(String msg, T body) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(msg, body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview() { return ok(service.overview(tenant())); }

    @PostMapping("/risks") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addRisk(@RequestBody RiskBody b) { return created("Risk added", service.addRisk(tenant(), b, me())); }

    @PutMapping("/risks/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> editRisk(@PathVariable UUID id, @RequestBody RiskBody b) { return ok(service.editRisk(tenant(), id, b, me())); }

    @PostMapping("/risks/{id}/retire") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> retireRisk(@PathVariable UUID id, @RequestBody ReasonBody b) { return ok(service.retireRisk(tenant(), id, b.reason(), me())); }

    @PostMapping("/risks/{id}/responses") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addResponse(@PathVariable UUID id, @RequestBody QualityManagementService.ResponseBody b) { return created("Response added", service.addResponse(tenant(), id, b, me())); }

    @PutMapping("/responses/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> editResponse(@PathVariable UUID id, @RequestBody QualityManagementService.ResponseBody b) { return ok(service.editResponse(tenant(), id, b, me())); }

    @PostMapping("/responses/{id}/retire") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> retireResponse(@PathVariable UUID id, @RequestBody ReasonBody b) { return ok(service.retireResponse(tenant(), id, b.reason(), me())); }

    @PostMapping("/responses/{id}/checks") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addCheck(@PathVariable UUID id, @RequestBody CheckBody b) { return created("Check recorded", service.addCheck(tenant(), id, b, me())); }

    @PostMapping("/deficiencies") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addDeficiency(@RequestBody DeficiencyBody b) { return created("Deficiency recorded", service.addDeficiency(tenant(), b, me())); }

    @PostMapping("/deficiencies/{id}/remediate") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> remediate(@PathVariable UUID id, @RequestBody TextBody b) { return ok(service.startRemediation(tenant(), id, b.text(), me())); }

    @PostMapping("/deficiencies/{id}/close") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> close(@PathVariable UUID id, @RequestBody TextBody b) { return ok(service.close(tenant(), id, b.text(), me())); }
}
