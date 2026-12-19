package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokGovernanceService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokGovernanceSettingsRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokRepMoveRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokRepresentativeRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokTrainingRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokReasonRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Representatives and training. A record only. Anyone with a brokerage role can read; managers add and change; only admins change the settings. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokGovernanceController {

    private final InsBrokGovernanceService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/representatives")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists representatives, optionally by status")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @PostMapping("/representatives")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a representative")
    public ResponseEntity<ApiResponse<UUID>> create(@RequestBody InsBrokRepresentativeRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Representative added", service.create(TenantContext.getTenantIdAsObject(), r.personName(), r.userId(),
                r.roleTitle(), r.reference(), r.startDate(), r.endDate(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/representatives/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes a representative who has not ended")
    public ResponseEntity<ApiResponse<Void>> update(@PathVariable UUID id, @RequestBody InsBrokRepresentativeRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.update(TenantContext.getTenantIdAsObject(), id, r.personName(), r.userId(), r.roleTitle(), r.reference(), r.startDate(), r.endDate());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @PostMapping("/representatives/{id}/move")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Suspends, reinstates or ends a representative")
    public ResponseEntity<ApiResponse<Void>> move(@PathVariable UUID id, @RequestBody InsBrokRepMoveRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.move(TenantContext.getTenantIdAsObject(), id, r.status(), r.endDate());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/representatives/{id}/training")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists a representative's training entries")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> training(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.training(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/representatives/{id}/training")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a training entry")
    public ResponseEntity<ApiResponse<UUID>> addTraining(@PathVariable UUID id, @RequestBody InsBrokTrainingRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Training added", service.addTraining(TenantContext.getTenantIdAsObject(), id, r.activity(), r.provider(),
                r.completedOn(), r.hours(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/training/{id}/void")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Voids a training entry with a reason")
    public ResponseEntity<ApiResponse<Void>> voidTraining(@PathVariable UUID id, @RequestBody InsBrokReasonRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.voidTraining(TenantContext.getTenantIdAsObject(), id, r.reason());
        return ResponseEntity.ok(ApiResponse.success("Voided", null));
    }

    @GetMapping("/governance-settings")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Shows the representative settings")
    public ResponseEntity<ApiResponse<Map<String, Object>>> settings() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/governance-settings")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Sets the representative settings")
    public ResponseEntity<ApiResponse<Void>> saveSettings(@RequestBody InsBrokGovernanceSettingsRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.saveSettings(TenantContext.getTenantIdAsObject(), r.expiryWindowDays(), r.yearlyHoursNote(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
