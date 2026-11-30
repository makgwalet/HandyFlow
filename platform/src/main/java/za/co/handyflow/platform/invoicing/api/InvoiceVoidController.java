package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceVoidService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing/invoices")
@RequiredArgsConstructor
public class InvoiceVoidController {

    private final InvoiceVoidService service;

    public record VoidBody(String reason) {}

    @PostMapping("/{id}/void")
    @PreAuthorize("hasAuthority('CREDIT_NOTE_APPROVE')")
    @Operation(summary = "Void an invoice nothing has happened to (no payment, credit note or write-off). It keeps its number and the ledger posting is reversed")
    public ResponseEntity<ApiResponse<Void>> voidInvoice(@PathVariable UUID id, @RequestBody VoidBody body) {
        service.voidInvoice(TenantContext.getTenantIdAsObject(), id, body == null ? null : body.reason(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Invoice voided", null));
    }
}
