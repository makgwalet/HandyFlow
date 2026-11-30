package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceApprovalService;
import za.co.handyflow.platform.invoicing.dto.InvoiceResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing")
@RequiredArgsConstructor
public class InvoiceApprovalController {

    private final InvoiceApprovalService service;

    public record LimitBody(BigDecimal threshold) {}
    public record LimitView(BigDecimal threshold) {}
    public record RejectBody(String reason) {}

    @GetMapping("/settings/approval")
    @PreAuthorize("hasAnyAuthority('SETTINGS_MANAGE', 'INVOICE_READ')")
    @Operation(summary = "The invoice total from which a draft needs approval before it is issued (empty: no approval)")
    public ResponseEntity<ApiResponse<LimitView>> limit() {
        return ResponseEntity.ok(ApiResponse.success(new LimitView(service.threshold(TenantContext.getTenantIdAsObject()))));
    }

    @PutMapping("/settings/approval")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Set, or clear with an empty value, the invoice total from which approval is needed")
    public ResponseEntity<ApiResponse<LimitView>> setLimit(@RequestBody LimitBody b) {
        return ResponseEntity.ok(ApiResponse.success(new LimitView(
                service.setThreshold(TenantContext.getTenantIdAsObject(), b.threshold(), TenantContext.getCurrentUserId()))));
    }

    @GetMapping("/invoices/{id}/approval")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Where this invoice stands in approval (empty when none was asked for)")
    public ResponseEntity<ApiResponse<InvoiceApprovalService.View>> view(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/invoices/{id}/approval/approve")
    @PreAuthorize("hasAuthority('INVOICE_APPROVE')")
    @Operation(summary = "Approve a large invoice and issue it")
    public ResponseEntity<ApiResponse<InvoiceResponse>> approve(@PathVariable UUID id) {
        var o = service.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(o.message(), o.invoice()));
    }

    @PostMapping("/invoices/{id}/approval/reject")
    @PreAuthorize("hasAuthority('INVOICE_APPROVE')")
    @Operation(summary = "Refuse a large invoice, with the reason; it stays a draft")
    public ResponseEntity<ApiResponse<InvoiceResponse>> reject(@PathVariable UUID id, @RequestBody RejectBody b) {
        var o = service.reject(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), b.reason());
        return ResponseEntity.ok(ApiResponse.success(o.message(), o.invoice()));
    }
}
