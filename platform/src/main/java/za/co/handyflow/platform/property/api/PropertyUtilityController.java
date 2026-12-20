package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyUtilityService;
import za.co.handyflow.platform.property.application.internal.PropertyUtilityService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Meters, readings, rates, utility billing and sharing a municipal bill (PR-27). Routes sit under the property id so the property scope check applies. */
@RestController
@RequestMapping("/api/v1/property/properties/{propertyId}/utilities")
@RequiredArgsConstructor
@Tag(name = "Property utilities")
public class PropertyUtilityController {

    private final PropertyUtilityService service;
    private final FeatureGuard featureGuard;

    public record BillRequest(String kind, int year, int month) {}
    public record ApportionRequest(String kind, int year, int month, BigDecimal billTotal, String method, boolean post) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }
    private static za.co.handyflow.platform.shared.TenantId t() { return TenantContext.getTenantIdAsObject(); }

    @GetMapping("/meters")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Meter>>> meters(@PathVariable UUID propertyId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.meters(t(), propertyId)));
    }

    @PostMapping("/meters")
    @PreAuthorize("hasAnyAuthority('PROPERTY_SETUP','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Meter>>> addMeter(@PathVariable UUID propertyId, @RequestBody MeterRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Meter added", service.addMeter(t(), new MeterRequest(propertyId, req.unitId(), req.kind(), req.number()))));
    }

    @PostMapping("/meters/{meterId}/readings")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_FINANCE','PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Meter>>> reading(@PathVariable UUID propertyId, @PathVariable UUID meterId, @RequestBody ReadingRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Reading saved", service.addReading(t(), meterId, req, user())));
    }

    @GetMapping("/tariffs")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Tariff>>> tariffs(@PathVariable UUID propertyId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.tariffs(t(), propertyId)));
    }

    @PutMapping("/tariffs")
    @PreAuthorize("hasAnyAuthority('PROPERTY_SETUP','PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Tariff>>> saveTariff(@PathVariable UUID propertyId, @RequestBody Tariff req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.saveTariff(t(), propertyId, req)));
    }

    @GetMapping("/preview")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<Result>> preview(@PathVariable UUID propertyId, @RequestParam String kind, @RequestParam int year, @RequestParam int month) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.preview(t(), propertyId, kind, year, month)));
    }

    @PostMapping("/bill")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Result>> bill(@PathVariable UUID propertyId, @RequestBody BillRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Billed", service.bill(t(), propertyId, req.kind(), req.year(), req.month(), user())));
    }

    @PostMapping("/apportion")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Result>> apportion(@PathVariable UUID propertyId, @RequestBody ApportionRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(req.post() ? "Billed" : "Preview", service.apportion(t(), propertyId, req.kind(), req.year(), req.month(), req.billTotal(), req.method(), req.post(), user())));
    }
}
