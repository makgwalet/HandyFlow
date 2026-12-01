package za.co.handyflow.platform.compliancetender.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.compliancetender.application.internal.TenderApprovalRules.Stage;
import za.co.handyflow.platform.compliancetender.application.internal.TenderApprovalService;
import za.co.handyflow.platform.compliancetender.dto.DecideTenderApprovalRequest;
import za.co.handyflow.platform.compliancetender.dto.SetTenderApprovalsRequiredRequest;
import za.co.handyflow.platform.compliancetender.dto.TenderApprovalResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Pricing approval, technical review and final package approval. Each step needs its own authority (checked here and again in the rules), and the person
 * who prepared the work cannot approve it.
 */
@RestController
@RequestMapping("/api/v1/compliance/tenders/{tenderId}/approvals")
@RequiredArgsConstructor
@Tag(name = "Compliance - Tender approvals", description = "Pricing approval, technical review and final package approval")
public class TenderApprovalController {

    private static final String CAN_DECIDE = "hasAnyAuthority('COMPLIANCE_PRICING_APPROVE','COMPLIANCE_TECHNICAL_REVIEW','COMPLIANCE_PACKAGE_APPROVE')";

    private final TenderApprovalService approvalService;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_READ','COMPLIANCE_MANAGE','COMPLIANCE_ADMIN','COMPLIANCE_PRICING_APPROVE','COMPLIANCE_TECHNICAL_REVIEW','COMPLIANCE_PACKAGE_APPROVE')")
    @Operation(summary = "Where the tender stands on its approvals, with the history of every decision")
    public ResponseEntity<ApiResponse<TenderApprovalResponse>> status(@PathVariable UUID tenderId) {
        featureGuard.requireModule("compliancetender");
        return ResponseEntity.ok(ApiResponse.success(approvalService.status(TenantContext.getTenantIdAsObject(), tenderId)));
    }

    @PostMapping("/{stage}/approve")
    @PreAuthorize(CAN_DECIDE)
    @Operation(summary = "Approve a step as it stands now. The approval ends if the work under it changes")
    public ResponseEntity<ApiResponse<TenderApprovalResponse>> approve(@PathVariable UUID tenderId, @PathVariable String stage,
                                                                       @Valid @RequestBody(required = false) DecideTenderApprovalRequest request) {
        featureGuard.requireModule("compliancetender");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Approved", approvalService.approve(
                TenantContext.getTenantIdAsObject(), tenderId, stageOf(stage), request == null ? null : request.note(), TenantContext.getCurrentUserId(), authorities())));
    }

    @PostMapping("/{stage}/reject")
    @PreAuthorize(CAN_DECIDE)
    @Operation(summary = "Reject a step, with a reason. Any approval of that step in force ends")
    public ResponseEntity<ApiResponse<TenderApprovalResponse>> reject(@PathVariable UUID tenderId, @PathVariable String stage,
                                                                      @Valid @RequestBody DecideTenderApprovalRequest request) {
        featureGuard.requireModule("compliancetender");
        return ResponseEntity.ok(ApiResponse.success("Rejected", approvalService.reject(
                TenantContext.getTenantIdAsObject(), tenderId, stageOf(stage), request.note(), TenantContext.getCurrentUserId(), authorities())));
    }

    @PutMapping("/required")
    @PreAuthorize("hasAuthority('COMPLIANCE_ADMIN')")
    @Operation(summary = "Switch approvals on or off for this tender (off needs a reason; audited)")
    public ResponseEntity<ApiResponse<TenderApprovalResponse>> setRequired(@PathVariable UUID tenderId, @Valid @RequestBody SetTenderApprovalsRequiredRequest request) {
        featureGuard.requireModule("compliancetender");
        return ResponseEntity.ok(ApiResponse.success(approvalService.setRequired(
                TenantContext.getTenantIdAsObject(), tenderId, request.required(), request.reason(), TenantContext.getCurrentUserId())));
    }

    private static Stage stageOf(String raw) {
        try {
            return Stage.valueOf(raw.trim().toUpperCase().replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException("Unknown approval step '" + raw + "'. Use PRICING, TECHNICAL_REVIEW or FINAL_PACKAGE.", HttpStatus.BAD_REQUEST, "UNKNOWN_APPROVAL_STEP");
        }
    }

    private static Set<String> authorities() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? Set.of() : auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
}
