package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertySchemeService;
import za.co.handyflow.platform.property.application.internal.PropertySchemeService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Community schemes (PR-32). Under /properties/{propertyId} so the property scope check applies. */
@RestController
@RequestMapping("/api/v1/property/properties/{propertyId}/scheme")
@RequiredArgsConstructor
@Tag(name = "Property community schemes")
public class PropertySchemeController {

    private final PropertySchemeService service;
    private final FeatureGuard featureGuard;

    public record CreateRequest(String name) {}
    public record MonthRequest(int year, int month) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<Scheme>> get(@PathVariable UUID propertyId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.scheme(TenantContext.getTenantIdAsObject(), propertyId)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('PROPERTY_SETUP','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Scheme>> create(@PathVariable UUID propertyId, @RequestBody CreateRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.create(TenantContext.getTenantIdAsObject(), propertyId, r.name())));
    }

    @GetMapping("/{schemeId}/members")
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Member>>> members(@PathVariable UUID propertyId, @PathVariable UUID schemeId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.members(TenantContext.getTenantIdAsObject(), schemeId)));
    }

    @PostMapping("/{schemeId}/members")
    @PreAuthorize("hasAnyAuthority('PROPERTY_SETUP','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Member>>> addMember(@PathVariable UUID propertyId, @PathVariable UUID schemeId, @RequestBody MemberRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.addMember(TenantContext.getTenantIdAsObject(), schemeId, r)));
    }

    @GetMapping("/{schemeId}/budget/{year}")
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<Budget>> budget(@PathVariable UUID propertyId, @PathVariable UUID schemeId, @PathVariable int year) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.budget(TenantContext.getTenantIdAsObject(), schemeId, year)));
    }

    @PutMapping("/{schemeId}/budget/{year}")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Budget>> saveLine(@PathVariable UUID propertyId, @PathVariable UUID schemeId, @PathVariable int year, @RequestBody BudgetRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.saveLine(TenantContext.getTenantIdAsObject(), schemeId, year, r)));
    }

    @PostMapping("/{schemeId}/levies")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<LevyResult>> raise(@PathVariable UUID propertyId, @PathVariable UUID schemeId, @RequestBody MonthRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.raiseMonth(TenantContext.getTenantIdAsObject(), schemeId, r.year(), r.month(), user())));
    }

    @PostMapping("/{schemeId}/special-levy")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<LevyResult>> special(@PathVariable UUID propertyId, @PathVariable UUID schemeId, @RequestBody SpecialRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.special(TenantContext.getTenantIdAsObject(), schemeId, r, user())));
    }

    @PostMapping("/{schemeId}/receipts")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Member>>> receipt(@PathVariable UUID propertyId, @PathVariable UUID schemeId, @RequestBody ReceiptRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.receipt(TenantContext.getTenantIdAsObject(), schemeId, r, user())));
    }

    @GetMapping("/{schemeId}/members/{memberId}/statement")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Statement>> statement(@PathVariable UUID propertyId, @PathVariable UUID schemeId, @PathVariable UUID memberId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.statement(TenantContext.getTenantIdAsObject(), schemeId, memberId)));
    }
}
