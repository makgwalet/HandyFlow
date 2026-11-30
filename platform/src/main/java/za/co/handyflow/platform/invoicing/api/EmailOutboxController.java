package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.EmailOutboxService;
import za.co.handyflow.platform.invoicing.application.internal.EmailOutboxService.Item;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing")
@RequiredArgsConstructor
public class EmailOutboxController {

    private final EmailOutboxService outbox;

    @GetMapping("/invoices/{id}/emails")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The emails sent about an invoice (reminders, receipts, the invoice itself) and how each went")
    public ResponseEntity<ApiResponse<List<Item>>> invoiceEmails(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(outbox.forDocument(TenantContext.getTenantIdAsObject(), "INVOICE", id)));
    }

    @GetMapping("/quotes/{id}/emails")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The emails sent about a quote and how each went")
    public ResponseEntity<ApiResponse<List<Item>>> quoteEmails(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(outbox.forDocument(TenantContext.getTenantIdAsObject(), "QUOTE", id)));
    }

    @PostMapping("/emails/{id}/retry")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Try again an email that could not be sent")
    public ResponseEntity<ApiResponse<Void>> retry(@PathVariable UUID id) {
        outbox.retry(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Email queued to try again", null));
    }
}
