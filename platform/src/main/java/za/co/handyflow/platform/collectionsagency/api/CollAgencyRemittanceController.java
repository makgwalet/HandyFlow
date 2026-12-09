package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyRemittanceApprovalService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyRemittanceApprovalService.RemittanceRequest;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyRemittanceApprovalService.Settings;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Optional two-person remittance: request, approve (with the bank payment reference) or reject. Off unless the setting is switched on. */
@RestController
@RequestMapping("/api/v1/collections-agency")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Remittance approval")
public class CollAgencyRemittanceController {

    private final CollAgencyRemittanceApprovalService service;
    private final FeatureGuard featureGuard;

    public record RemitRequestBody(LocalDate remittanceDate, BigDecimal commissionRatePctOverride) {}
    public record ApproveBody(String paymentReference, String selfApprovalReason) {}
    public record RejectBody(String note) {}
    public record SettingsBody(boolean requireRemittanceApproval, boolean allowSelfApproval) {}

    @GetMapping("/trust-settings")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/trust-settings")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Turn two-person remittance on or off, and whether a sole user may approve their own request with a reason")
    public ResponseEntity<ApiResponse<Settings>> saveSettings(@org.springframework.web.bind.annotation.RequestBody SettingsBody b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.saveSettings(TenantContext.getTenantIdAsObject(),
                b.requireRemittanceApproval(), b.allowSelfApproval())));
    }

    @GetMapping("/clients/{clientId}/remittance-requests")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<RemittanceRequest>>> list(@PathVariable UUID clientId) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/remittance-requests")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RemittanceRequest>> request(@PathVariable UUID clientId, @org.springframework.web.bind.annotation.RequestBody(required = false) RemitRequestBody b) {
        featureGuard.requireModule("collectionsagency");
        RemittanceRequest r = service.request(TenantContext.getTenantIdAsObject(), clientId,
                b == null ? null : b.remittanceDate(), b == null ? null : b.commissionRatePctOverride(),
                TenantContext.getCurrentUserId());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Remittance requested", r));
    }

    @PostMapping("/remittance-requests/{id}/approve")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RemittanceRequest>> approve(@PathVariable UUID id, @org.springframework.web.bind.annotation.RequestBody ApproveBody b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Remittance approved and processed",
                service.approve(TenantContext.getTenantIdAsObject(), id, b == null ? null : b.paymentReference(),
                        b == null ? null : b.selfApprovalReason(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/remittance-requests/{id}/reject")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RemittanceRequest>> reject(@PathVariable UUID id, @org.springframework.web.bind.annotation.RequestBody(required = false) RejectBody b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Remittance request rejected",
                service.reject(TenantContext.getTenantIdAsObject(), id, b == null ? null : b.note(), TenantContext.getCurrentUserId())));
    }
}
