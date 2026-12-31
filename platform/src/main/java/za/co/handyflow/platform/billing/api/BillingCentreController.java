package za.co.handyflow.platform.billing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.invoicing.BillingRecords;
import za.co.handyflow.platform.billing.invoicing.Marketplace;
import za.co.handyflow.platform.billing.invoicing.ModuleUsage;
import za.co.handyflow.platform.billing.invoicing.SubscriptionCatalogue;
import za.co.handyflow.platform.billing.invoicing.SubscriptionInvoices;
import za.co.handyflow.platform.identity.TenantBillingDetails;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** What the Billing and Marketplace screens read. Changing the subscription itself is in {@link BillingChangesController}. The company always comes from the token. */
@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
@Tag(name = "Billing", description = "Subscription and plan management")
public class BillingCentreController {

    public record DetailsRequest(@Size(max = 255) String contactName, @Email @Size(max = 255) String email, @Size(max = 50) String phone, @Size(max = 50) String purchaseOrderNumber) {}

    public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {}

    private final SubscriptionCatalogue catalogue;
    private final Marketplace marketplace;
    private final ModuleUsage usage;
    private final BillingRecords records;
    private final SubscriptionInvoices invoices;
    private final TenantBillingDetails details;

    @GetMapping("/catalogue")
    @Operation(summary = "Modules, tiers and plans with list prices with and without VAT, what each needs and works with. Public: it is the same for everyone")
    public ResponseEntity<ApiResponse<SubscriptionCatalogue.View>> catalogue() {
        return ResponseEntity.ok(ApiResponse.success(catalogue.view()));
    }

    @GetMapping("/marketplace")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "How our company stands with every module, and at most three suggestions with the reason")
    public ResponseEntity<ApiResponse<Marketplace.View>> marketplace() {
        return ResponseEntity.ok(ApiResponse.success(marketplace.of(tenant())));
    }

    @GetMapping("/module-usage")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "What our company uses of each module now, what that costs above its tier, and a cheaper tier when there is one")
    public ResponseEntity<ApiResponse<List<ModuleUsage.Usage>>> moduleUsage() { return ResponseEntity.ok(ApiResponse.success(usage.of(tenant()))); }

    @GetMapping("/history")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "Every change to our subscription, newest first")
    public ResponseEntity<ApiResponse<BillingRecords.Page<BillingRecords.Event>>> history(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.success(records.history(tenant(), page, size)));
    }

    @GetMapping("/documents")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "Our invoices, credit notes, payments and refunds in one list, newest first")
    public ResponseEntity<ApiResponse<BillingRecords.Page<BillingRecords.Document>>> documents(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.success(records.documents(tenant(), page, size)));
    }

    @GetMapping("/credit-notes/{id}/pdf")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "Download one of our credit notes")
    public ResponseEntity<byte[]> creditNote(@PathVariable UUID id) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"handyflow-credit-note-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF).body(invoices.creditNotePdfForCompany(tenant(), id));
    }

    @PostMapping("/changes/{id}/reason")
    @PreAuthorize("hasAuthority('BILLING_MANAGE')")
    @Operation(summary = "Why we removed a module. Optional, and only after the removal")
    public ResponseEntity<ApiResponse<Void>> reason(@PathVariable UUID id, @Valid @RequestBody ReasonRequest req) {
        records.removalReason(tenant(), id, req.reason(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Thank you", null));
    }

    @GetMapping("/details")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "Who our HandyFlow invoices go to, our VAT number and our order number")
    public ResponseEntity<ApiResponse<TenantBillingDetails.Details>> details() {
        return ResponseEntity.ok(ApiResponse.success(details.get(tenant())));
    }

    @PutMapping("/details")
    @PreAuthorize("hasAuthority('BILLING_MANAGE')")
    @Operation(summary = "Change the billing contact and our order number")
    public ResponseEntity<ApiResponse<TenantBillingDetails.Details>> updateDetails(@Valid @RequestBody DetailsRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Saved", details.update(tenant(), req.contactName(), req.email(), req.phone(), req.purchaseOrderNumber())));
    }

    private static UUID tenant() { return TenantContext.getTenantIdAsObject().getValue(); }
}
