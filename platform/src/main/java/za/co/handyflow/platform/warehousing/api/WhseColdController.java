package za.co.handyflow.platform.warehousing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.warehousing.application.internal.WhseColdService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Cold-chain: optional temperature limits per location, readings typed in by staff, and excursions to acknowledge. Nothing is blocked or moved automatically. */
@RestController
@RequestMapping("/api/v1/warehousing/temperature")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Cold chain", description = "Temperature limits, readings and excursions")
public class WhseColdController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String RECORD = "hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_DISPATCH','WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String WORK = "hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhseColdService service;
    private final FeatureGuard featureGuard;

    public record LimitsRequest(BigDecimal minC, BigDecimal maxC) {}
    public record ReadingRequest(@NotNull UUID locationId, @NotNull BigDecimal readingC, Instant readAt, String note) {}
    public record AckRequest(@NotNull String note) {}

    @GetMapping("/limits")
    @PreAuthorize(READ)
    @Operation(summary = "Locations that have temperature limits")
    public ResponseEntity<ApiResponse<List<WhseColdService.Limits>>> limits() {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.limits(TenantContext.getTenantIdAsObject(), null)));
    }

    @PutMapping("/locations/{locationId}/limits")
    @PreAuthorize(WORK)
    @Operation(summary = "Set a location's lowest and/or highest temperature (-80 to 60, one decimal). Audited")
    public ResponseEntity<ApiResponse<WhseColdService.Limits>> setLimits(@PathVariable UUID locationId, @Valid @RequestBody LimitsRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Limits saved", service.setLimits(TenantContext.getTenantIdAsObject(), locationId, req.minC(), req.maxC(), TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/locations/{locationId}/limits")
    @PreAuthorize(WORK)
    @Operation(summary = "Take a location's limits away. Earlier readings keep the limits they were checked against. Audited")
    public ResponseEntity<ApiResponse<Void>> clearLimits(@PathVariable UUID locationId) {
        featureGuard.requireModule("warehousing");
        service.clearLimits(TenantContext.getTenantIdAsObject(), locationId, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Limits removed", null));
    }

    @GetMapping("/readings")
    @PreAuthorize(READ)
    @Operation(summary = "Readings, newest first (at most 500). Filters: location, from, to, excursionsOnly, openOnly (excursions not yet acknowledged)")
    public ResponseEntity<ApiResponse<List<WhseColdService.Reading>>> readings(@RequestParam(required = false) UUID locationId, @RequestParam(required = false) Instant from,
                                                                                @RequestParam(required = false) Instant to, @RequestParam(defaultValue = "false") boolean excursionsOnly,
                                                                                @RequestParam(defaultValue = "false") boolean openOnly) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.readings(TenantContext.getTenantIdAsObject(), locationId, from, to, excursionsOnly, openOnly, null)));
    }

    @PostMapping("/readings")
    @PreAuthorize(RECORD)
    @Operation(summary = "Type in a temperature reading (time defaults to now; up to 31 days back). Outside the location's limits it becomes an excursion. Nothing is blocked or moved. Audited")
    public ResponseEntity<ApiResponse<WhseColdService.Reading>> record(@Valid @RequestBody ReadingRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Reading recorded", service.record(TenantContext.getTenantIdAsObject(), req.locationId(), req.readingC(), req.readAt(), req.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/readings/{id}/acknowledge")
    @PreAuthorize(WORK)
    @Operation(summary = "Acknowledge an excursion with a note on what was done (5 to 300 characters). The reading itself is never changed. Audited")
    public ResponseEntity<ApiResponse<WhseColdService.Reading>> acknowledge(@PathVariable UUID id, @Valid @RequestBody AckRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Excursion acknowledged", service.acknowledge(TenantContext.getTenantIdAsObject(), id, req.note(), TenantContext.getCurrentUserId())));
    }
}
