package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.catalogue.PriceListSummary;
import za.co.handyflow.platform.invoicing.application.internal.CustomerPriceListService;
import za.co.handyflow.platform.invoicing.domain.model.CustomerPriceRules;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing")
@RequiredArgsConstructor
public class CustomerPriceListController {

    private final CustomerPriceListService service;

    public record ListBody(UUID priceListId) {}
    public record PricesBody(Collection<UUID> itemIds) {}

    @GetMapping("/price-lists")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The company's price lists, to choose one for a customer")
    public ResponseEntity<ApiResponse<List<PriceListSummary>>> lists() {
        return ResponseEntity.ok(ApiResponse.success(service.lists(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/customers/{customerId}/price-list")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The price list this customer buys on (empty when they pay the normal prices)")
    public ResponseEntity<ApiResponse<CustomerPriceListService.Assignment>> get(@PathVariable UUID customerId) {
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), customerId)));
    }

    @PutMapping("/customers/{customerId}/price-list")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Set the price list for this customer's future quotes and invoices; none goes back to the normal prices")
    public ResponseEntity<ApiResponse<CustomerPriceListService.Assignment>> put(@PathVariable UUID customerId, @RequestBody ListBody b) {
        return ResponseEntity.ok(ApiResponse.success(
                service.set(TenantContext.getTenantIdAsObject(), customerId, b.priceListId(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/customers/{customerId}/item-prices")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "What this customer is charged for catalogue items: their list's price where it has one, else the normal price")
    public ResponseEntity<ApiResponse<List<CustomerPriceRules.Price>>> prices(@PathVariable UUID customerId, @RequestBody PricesBody b) {
        return ResponseEntity.ok(ApiResponse.success(new java.util.ArrayList<>(
                service.prices(TenantContext.getTenantIdAsObject(), customerId, b.itemIds()).values())));
    }
}
