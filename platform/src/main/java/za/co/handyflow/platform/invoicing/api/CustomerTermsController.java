package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.CustomerTermsService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing")
@RequiredArgsConstructor
public class CustomerTermsController {

    private final CustomerTermsService service;

    public record TermsBody(String terms) {}
    public record TermsView(String terms) {}

    @GetMapping("/customers/{customerId}/payment-terms")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The payment terms agreed with this customer (empty when the company's terms apply)")
    public ResponseEntity<ApiResponse<TermsView>> get(@PathVariable UUID customerId) {
        return ResponseEntity.ok(ApiResponse.success(new TermsView(service.get(TenantContext.getTenantIdAsObject(), customerId))));
    }

    @PutMapping("/customers/{customerId}/payment-terms")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Set the payment terms for this customer's future invoices; blank goes back to the company's terms")
    public ResponseEntity<ApiResponse<TermsView>> put(@PathVariable UUID customerId, @RequestBody TermsBody b) {
        return ResponseEntity.ok(ApiResponse.success(new TermsView(
                service.save(TenantContext.getTenantIdAsObject(), customerId, b.terms(), TenantContext.getCurrentUserId()))));
    }
}
