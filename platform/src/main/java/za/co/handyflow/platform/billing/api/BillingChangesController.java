package za.co.handyflow.platform.billing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.invoicing.BillingOverview;
import za.co.handyflow.platform.billing.invoicing.ChangeService;
import za.co.handyflow.platform.billing.invoicing.SubscriptionInvoices;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a company sees and changes about its own subscription. The company always comes from the token. */
@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
@Tag(name = "Billing", description = "Subscription and plan management")
public class BillingChangesController {

    public record PreviewRequest(@NotEmpty @Size(max = 20) List<ChangeService.Request> changes) {}

    public record ConfirmRequest(@NotNull UUID quoteId) {}

    private final ChangeService changes;
    private final BillingOverview overview;
    private final SubscriptionInvoices invoices;

    @GetMapping("/overview")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "State, next charge, balance and changes waiting for the end of the period")
    public ResponseEntity<ApiResponse<BillingOverview.View>> overview() {
        return ResponseEntity.ok(ApiResponse.success(overview.of(tenant())));
    }

    @PostMapping("/changes/preview")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "What a change costs now and from the next period. Changes nothing. The price holds for 30 minutes")
    public ResponseEntity<ApiResponse<ChangeService.Result>> preview(@Valid @RequestBody PreviewRequest req) {
        return ResponseEntity.ok(ApiResponse.success(changes.preview(tenant(), req.changes(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/changes")
    @PreAuthorize("hasAuthority('BILLING_MANAGE')")
    @Operation(summary = "Make a previewed change: an upgrade starts now, a downgrade when the period ends")
    public ResponseEntity<ApiResponse<ChangeService.Result>> confirm(@Valid @RequestBody ConfirmRequest req) {
        return ResponseEntity.ok(ApiResponse.success(changes.confirm(tenant(), req.quoteId(), TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/changes/{id}")
    @PreAuthorize("hasAuthority('BILLING_MANAGE')")
    @Operation(summary = "Undo a change that has not started yet")
    public ResponseEntity<ApiResponse<Void>> undo(@PathVariable UUID id) {
        changes.undo(tenant(), id, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Change undone", null));
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "Our invoices from HandyFlow")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> invoices(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(invoices.forCompany(tenant(), page, size)));
    }

    @GetMapping("/invoices/{id}/pdf")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "Download one of our invoices")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"handyflow-invoice-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF).body(invoices.pdfForCompany(tenant(), id));
    }

    private static UUID tenant() { return TenantContext.getTenantIdAsObject().getValue(); }
}
