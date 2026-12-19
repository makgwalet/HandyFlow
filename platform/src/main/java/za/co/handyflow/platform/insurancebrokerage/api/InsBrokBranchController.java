package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokBranchService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokBranchRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokBranchSwitchRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Branches. Everything here is for admins: it decides who can see which clients. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokBranchController {

    private final InsBrokBranchService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/branch-settings")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Shows whether branch access is on")
    public ResponseEntity<ApiResponse<Map<String, Object>>> settings() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/branch-settings")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Turns branch access on or off")
    public ResponseEntity<ApiResponse<Void>> setSwitch(@RequestBody InsBrokBranchSwitchRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.setSwitch(TenantContext.getTenantIdAsObject(), r.branchScopeOn(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/client-branches")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the branch of each client")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> clientBranches() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.clientBranches(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/user-branches")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the branch of each person")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> userBranches() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.userBranches(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/clients/{id}/branch")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Puts a client in a branch or takes it out")
    public ResponseEntity<ApiResponse<Void>> setClientBranch(@PathVariable UUID id, @RequestBody InsBrokBranchRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.setClientBranch(TenantContext.getTenantIdAsObject(), id, r.branchLabelId());
        return ResponseEntity.ok(ApiResponse.success("Branch saved", null));
    }

    @PutMapping("/user-branches/{userId}")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Puts a person in a branch or takes them out")
    public ResponseEntity<ApiResponse<Void>> setUserBranch(@PathVariable UUID userId, @RequestBody InsBrokBranchRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.setUserBranch(TenantContext.getTenantIdAsObject(), userId, r.branchLabelId());
        return ResponseEntity.ok(ApiResponse.success("Branch saved", null));
    }
}
