package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.BillingRunService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** Bill many customers from one template. Staff only; an API key cannot reach this path. */
@RestController
@RequestMapping("/api/v1/invoicing/billing-runs")
@RequiredArgsConstructor
public class BillingRunController {

    private final BillingRunService service;

    @PostMapping
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Create one invoice per chosen customer from one template; optionally issue them. The same runKey returns the earlier result.")
    public ResponseEntity<ApiResponse<BillingRunService.Result>> run(@RequestBody BillingRunService.Request body) {
        return ResponseEntity.ok(ApiResponse.success(service.run(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), body)));
    }
}
