package za.co.handyflow.platform.agriculture.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.agriculture.application.internal.AgFarmAccessService;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules.Scope;
import za.co.handyflow.platform.agriculture.dto.FarmAccessResponse;
import za.co.handyflow.platform.agriculture.dto.SetFarmAccessRequest;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Where an owner sets which farms a user may use. Owners only; a user limited to certain farms cannot reach it. */
@RestController
@RequestMapping("/api/v1/agriculture/farm-access")
@RequiredArgsConstructor
@Tag(name = "Agriculture - Farm access", description = "Which farms a user may use")
public class AgFarmAccessController {

    private final AgFarmAccessService accessService;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('AGRICULTURE_ADMIN')")
    @Operation(summary = "Which farms a user may use")
    public ResponseEntity<ApiResponse<FarmAccessResponse>> getAccess(@RequestParam UUID userId) {
        featureGuard.requireModule("agriculture");
        return ResponseEntity.ok(ApiResponse.success(toResponse(userId, accessService.scopeOf(userId))));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('AGRICULTURE_ADMIN')")
    @Operation(summary = "Set which farms a user may use")
    public ResponseEntity<ApiResponse<FarmAccessResponse>> setAccess(@RequestParam UUID userId, @RequestBody SetFarmAccessRequest request) {
        featureGuard.requireModule("agriculture");
        Scope scope = accessService.setScope(userId, request.restricted(), request.farmIds() == null ? List.of() : request.farmIds());
        return ResponseEntity.ok(ApiResponse.success(toResponse(userId, scope)));
    }

    private static FarmAccessResponse toResponse(UUID userId, Scope scope) {
        List<UUID> ids = scope.farmIds().stream().sorted(Comparator.comparing(UUID::toString)).toList();
        return new FarmAccessResponse(userId, scope.restricted(), ids);
    }
}
