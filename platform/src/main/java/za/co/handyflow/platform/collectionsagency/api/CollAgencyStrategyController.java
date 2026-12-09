package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStrategyService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStrategyService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Agency strategies: written by an administrator, applied as suggestions a collector marks done. Nothing is sent or created automatically. */
@RestController
@RequestMapping("/api/v1/collections-agency/strategies")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Strategies")
public class CollAgencyStrategyController {

    private final CollAgencyStrategyService service;
    private final FeatureGuard featureGuard;

    public record ActiveBody(boolean active) {}

    @GetMapping
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<StrategyView>>> list() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<StrategyView>> create(@RequestBody Body b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Strategy saved", service.create(TenantContext.getTenantIdAsObject(), b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Change a strategy. A step on the same day keeps what was already done on accounts")
    public ResponseEntity<ApiResponse<StrategyView>> update(@PathVariable UUID id, @RequestBody Body b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Strategy saved", service.update(TenantContext.getTenantIdAsObject(), id, b)));
    }

    @PostMapping("/{id}/active")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<StrategyView>> setActive(@PathVariable UUID id, @RequestBody ActiveBody b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setActive(TenantContext.getTenantIdAsObject(), id, b.active())));
    }

    @GetMapping("/suggestions")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "The next step for each open account, by days since placement. mine=true limits to the caller's own accounts")
    public ResponseEntity<ApiResponse<Overview>> suggestions(@RequestParam(defaultValue = "false") boolean mine) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.suggestions(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), mine, LocalDate.now())));
    }

    @PostMapping("/accounts/{accountId}/steps/{stepId}/done")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Mark the suggested step done on an account. Refused if it is no longer the next step")
    public ResponseEntity<ApiResponse<Void>> done(@PathVariable UUID accountId, @PathVariable UUID stepId) {
        featureGuard.requireModule("collectionsagency");
        service.markDone(TenantContext.getTenantIdAsObject(), accountId, stepId, TenantContext.getCurrentUserId(), LocalDate.now());
        return ResponseEntity.ok(ApiResponse.success("Recorded", null));
    }
}
