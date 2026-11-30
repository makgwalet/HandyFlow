package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.invoicing.application.internal.RetainerOverageService;
import za.co.handyflow.platform.invoicing.dto.InvoiceResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Billing the hours a retainer's client used beyond the committed hours. */
@RestController
@RequestMapping("/api/v1/invoicing/invoices")
@RequiredArgsConstructor
public class RetainerOverageController {

    private final RetainerOverageService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/{id}/overage")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The hours over this retainer's commitment, how many are still unbilled and the overage invoices already made")
    public ResponseEntity<ApiResponse<RetainerOverageService.View>> view(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/{id}/overage-invoice")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Make a draft invoice for the unbilled hours over this retainer's commitment, at the retainer's hourly rate")
    public ResponseEntity<ApiResponse<InvoiceResponse>> create(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Overage invoice drafted",
                service.create(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
