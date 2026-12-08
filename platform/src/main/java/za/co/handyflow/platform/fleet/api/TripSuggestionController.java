package za.co.handyflow.platform.fleet.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fleet.application.internal.TripSuggestionService;
import za.co.handyflow.platform.fleet.dto.TripSuggestionDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.UserContext;

import java.util.UUID;

@Tag(name = "Fleet - Trips from tracker data")
@RestController
@RequestMapping("/api/v1/fleet/trip-suggestions")
@RequiredArgsConstructor
public class TripSuggestionController {

    private final TripSuggestionService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Trips worked out from tracker data; pending ones by default")
    public ResponseEntity<ApiResponse<Page<TripSuggestionDtos.Suggestion>>> list(
            @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status, page, size)));
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_TRIP_RECORD')")
    @Operation(summary = "Confirm a suggested trip as Business, Private or Commute; it becomes a completed logbook trip")
    public ResponseEntity<ApiResponse<TripSuggestionDtos.Suggestion>> confirm(@PathVariable UUID id, @Valid @RequestBody TripSuggestionDtos.Confirm request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Trip added to the logbook",
                service.confirm(TenantContext.getTenantIdAsObject(), UserContext.getCurrentUserId(), id, request)));
    }

    @PostMapping("/{id}/dismiss")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_TRIP_RECORD')")
    @Operation(summary = "Dismiss a suggested trip (it stays out of the logbook)")
    public ResponseEntity<ApiResponse<TripSuggestionDtos.Suggestion>> dismiss(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Suggestion dismissed",
                service.dismiss(TenantContext.getTenantIdAsObject(), UserContext.getCurrentUserId(), id)));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Whether trip suggestions are switched on, and how many are waiting")
    public ResponseEntity<ApiResponse<TripSuggestionDtos.Settings>> settings() {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('FLEET_ADMIN')")
    @Operation(summary = "Switch trip suggestions on or off")
    public ResponseEntity<ApiResponse<TripSuggestionDtos.Settings>> updateSettings(@Valid @RequestBody TripSuggestionDtos.SettingsUpdate request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Saved",
                service.updateSettings(TenantContext.getTenantIdAsObject(), UserContext.getCurrentUserId(), request.enabled())));
    }
}
