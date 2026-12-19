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
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokProductService;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokQuoteService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokProductRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokQuoteMoveRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokQuoteRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokQuoteRequestRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The insurer product list, quote requests, quotes and saved comparisons. Anyone with a brokerage role can read; managers add and change. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokQuoteController {

    private final InsBrokQuoteService quotes;
    private final InsBrokProductService products;
    private final FeatureGuard featureGuard;

    @GetMapping("/products")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists insurer products")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listProducts(@RequestParam(required = false) UUID insurerId, @RequestParam(defaultValue = "false") boolean activeOnly) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(products.list(TenantContext.getTenantIdAsObject(), insurerId, activeOnly)));
    }

    @PostMapping("/products")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds an insurer product")
    public ResponseEntity<ApiResponse<UUID>> createProduct(@RequestBody InsBrokProductRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Product added", products.create(TenantContext.getTenantIdAsObject(), r.insurerId(), r.name(), r.lineOfBusiness(), r.notes(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/products/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes an insurer product")
    public ResponseEntity<ApiResponse<Void>> updateProduct(@PathVariable UUID id, @RequestBody InsBrokProductRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        products.update(TenantContext.getTenantIdAsObject(), id, r.name(), r.lineOfBusiness(), r.notes());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @PostMapping("/products/{id}/on")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Switches an insurer product on")
    public ResponseEntity<ApiResponse<Void>> productOn(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        products.setActive(TenantContext.getTenantIdAsObject(), id, true);
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @PostMapping("/products/{id}/off")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Switches an insurer product off")
    public ResponseEntity<ApiResponse<Void>> productOff(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        products.setActive(TenantContext.getTenantIdAsObject(), id, false);
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/quote-requests")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists quote requests, optionally by status")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(quotes.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @PostMapping("/quote-requests")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Requests quotes for a client")
    public ResponseEntity<ApiResponse<UUID>> create(@RequestBody InsBrokQuoteRequestRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Quote requested", quotes.create(TenantContext.getTenantIdAsObject(), r.clientId(), r.lineOfBusiness(), r.description(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/quote-requests/{id}/move")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Moves a quote request to its next step")
    public ResponseEntity<ApiResponse<Void>> move(@PathVariable UUID id, @RequestBody InsBrokQuoteMoveRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        quotes.move(TenantContext.getTenantIdAsObject(), id, r.status(), r.quoteId(), r.note(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/quote-requests/{id}/quotes")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the quotes on a quote request")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listQuotes(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(quotes.quotes(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/quote-requests/{id}/quotes")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds an insurer's quote")
    public ResponseEntity<ApiResponse<UUID>> addQuote(@PathVariable UUID id, @RequestBody InsBrokQuoteRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Quote added", quotes.addQuote(TenantContext.getTenantIdAsObject(), id, r.insurerId(), r.productId(), r.premium(), r.frequency(),
                r.excess(), r.sumInsured(), r.receivedOn(), r.validUntil(), r.limits(), r.exclusions(), r.conditions(), r.benefits(), r.adviserNote(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/quotes/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes a quote that has not been presented")
    public ResponseEntity<ApiResponse<Void>> updateQuote(@PathVariable UUID id, @RequestBody InsBrokQuoteRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        quotes.updateQuote(TenantContext.getTenantIdAsObject(), id, r.productId(), r.premium(), r.frequency(), r.excess(), r.sumInsured(), r.receivedOn(), r.validUntil(),
                r.limits(), r.exclusions(), r.conditions(), r.benefits(), r.adviserNote());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/quote-requests/{id}/comparisons")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the saved comparisons of a quote request")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> comparisons(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(quotes.comparisons(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/quote-requests/{id}/comparisons")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Saves a copy of the quotes as a comparison")
    public ResponseEntity<ApiResponse<Integer>> saveComparison(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Comparison saved", quotes.saveComparison(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
