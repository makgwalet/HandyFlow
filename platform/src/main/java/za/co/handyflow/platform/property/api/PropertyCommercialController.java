package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.CommercialLeaseService;
import za.co.handyflow.platform.property.application.internal.CommercialLeaseService.*;
import za.co.handyflow.platform.property.application.internal.LateChargeService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Commercial leases and late charges (PR-10). Reads PROPERTY_READ, lease terms PROPERTY_LEASE, money PROPERTY_FINANCE, late charge settings PROPERTY_ADMIN. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property commercial leases and late charges")
public class PropertyCommercialController {

    private final CommercialLeaseService commercial;
    private final LateChargeService late;
    private final FeatureGuard featureGuard;

    public record TurnoverBody(int year, int month, BigDecimal turnover) {}
    public record PostBody(boolean allowPartial) {}
    public record OpexBody(BigDecimal actualCosts) {}

    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID user() { return TenantContext.getCurrentUserId(); }

    @GetMapping("/leases/{id}/commercial")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<Terms>> terms(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(commercial.terms(tenant(), id)));
    }

    @PutMapping("/leases/{id}/commercial")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<Terms>> setTerms(@PathVariable UUID id, @RequestBody Terms body) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", commercial.setTerms(tenant(), id, body)));
    }

    @GetMapping("/leases/{id}/turnover")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<TurnoverView>> turnover(@PathVariable UUID id, @RequestParam int year) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(commercial.turnover(tenant(), id, year)));
    }

    @PutMapping("/leases/{id}/turnover")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> record(@PathVariable UUID id, @RequestBody TurnoverBody b) {
        featureGuard.requireModule("property");
        commercial.recordTurnover(tenant(), id, b.year(), b.month(), b.turnover(), user());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @PostMapping("/leases/{id}/turnover/{year}/charge")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<TurnoverView>> chargeTurnover(@PathVariable UUID id, @PathVariable int year, @RequestBody(required = false) PostBody b) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Charged", commercial.postTurnover(tenant(), id, year, b != null && b.allowPartial(), user())));
    }

    @PostMapping("/leases/{id}/opex/{year}/preview")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<OpexView>> opexPreview(@PathVariable UUID id, @PathVariable int year, @RequestBody OpexBody b) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(commercial.opex(tenant(), id, year, b.actualCosts())));
    }

    @PostMapping("/leases/{id}/opex/{year}/charge")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<OpexView>> opexCharge(@PathVariable UUID id, @PathVariable int year, @RequestBody OpexBody b) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Charged", commercial.postOpex(tenant(), id, year, b.actualCosts(), user())));
    }

    @GetMapping("/late-charges/settings")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<LateChargeService.Settings>> lateSettings() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(late.settings(tenant())));
    }

    @PutMapping("/late-charges/settings")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<LateChargeService.Settings>> saveLate(@RequestBody LateChargeService.Settings s) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", late.save(tenant(), s)));
    }

    @GetMapping("/late-charges/preview")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<LateChargeService.Result>> latePreview(@RequestParam int year, @RequestParam int month) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(late.preview(tenant(), year, month, LocalDate.now())));
    }

    @PostMapping("/late-charges/run")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<LateChargeService.Result>> lateRun(@RequestParam int year, @RequestParam int month) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Done", late.run(tenant(), year, month, LocalDate.now(), user())));
    }
}
