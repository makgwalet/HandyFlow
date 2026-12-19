package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokOnboardingService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokOnboardingDecisionRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokOnboardingItemRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokOnboardingStatusRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokOnboardingTemplateRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Client onboarding checklists. Anyone with a brokerage role can read; managers work the items; admins set up the list, verify and decide. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokOnboardingController {

    private final InsBrokOnboardingService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/onboarding-templates")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the checklist items the company asks for")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> templates() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.templates(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/onboarding-templates")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a checklist item for a type of client")
    public ResponseEntity<ApiResponse<UUID>> addTemplate(@RequestBody InsBrokOnboardingTemplateRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Item added", service.addTemplate(TenantContext.getTenantIdAsObject(), req.clientType(),
                req.itemName(), req.description(), !Boolean.FALSE.equals(req.required()), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/onboarding-templates/{id}/retire")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Stops a checklist item being copied to new clients")
    public ResponseEntity<ApiResponse<Void>> retireTemplate(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        service.retireTemplate(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Item retired", null));
    }

    @GetMapping("/clients/{clientId}/onboarding")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Shows a client's onboarding checklist and decisions")
    public ResponseEntity<ApiResponse<Map<String, Object>>> forClient(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.forClient(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/onboarding/start")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Starts onboarding for a client from the company checklist")
    public ResponseEntity<ApiResponse<Integer>> start(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Onboarding started",
                service.start(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/clients/{clientId}/onboarding/items")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds an extra checklist item for one client")
    public ResponseEntity<ApiResponse<UUID>> addItem(@PathVariable UUID clientId, @RequestBody InsBrokOnboardingItemRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Item added", service.addItem(TenantContext.getTenantIdAsObject(), clientId, req.itemName(),
                !Boolean.FALSE.equals(req.required()), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/onboarding-items/{itemId}/status")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Moves a checklist item to a new status, verifying is for admins")
    public ResponseEntity<ApiResponse<Void>> status(@PathVariable UUID itemId, @RequestBody InsBrokOnboardingStatusRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        service.changeStatus(TenantContext.getTenantIdAsObject(), itemId, req.status(), req.evidenceReference(), req.reason(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Item saved", null));
    }

    @PostMapping("/clients/{clientId}/onboarding/decision")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Records a decision on a client's onboarding")
    public ResponseEntity<ApiResponse<Void>> decide(@PathVariable UUID clientId, @RequestBody InsBrokOnboardingDecisionRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        service.decide(TenantContext.getTenantIdAsObject(), clientId, req.decision(), req.note(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Decision recorded", null));
    }
}
