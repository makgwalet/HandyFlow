package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceClientDetailsService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing/invoices/{id}/client-details")
@RequiredArgsConstructor
public class InvoiceClientDetailsController {

    private final InvoiceClientDetailsService service;

    public record Body(String address, String vatNumber) {}

    @GetMapping
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "A walk-in customer's address and VAT number on this invoice")
    public ResponseEntity<ApiResponse<InvoiceClientDetailsService.View>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Set a walk-in customer's address and VAT number, also after the invoice is issued")
    public ResponseEntity<ApiResponse<InvoiceClientDetailsService.View>> put(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.ok(ApiResponse.success(service.update(TenantContext.getTenantIdAsObject(), id, b.address(), b.vatNumber())));
    }
}
