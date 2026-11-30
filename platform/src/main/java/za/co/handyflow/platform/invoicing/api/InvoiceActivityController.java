package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceActivityService;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceActivityRules.Event;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing")
@RequiredArgsConstructor
public class InvoiceActivityController {

    private final InvoiceActivityService activity;

    @GetMapping("/invoices/{id}/activity")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Everything that has happened to an invoice: issued, emailed, paid, credited, written off; newest first")
    public ResponseEntity<ApiResponse<List<Event>>> activity(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(activity.forInvoice(TenantContext.getTenantIdAsObject(), id)));
    }
}
