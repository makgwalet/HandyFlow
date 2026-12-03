package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.TaxDocumentService;
import za.co.handyflow.platform.accountant.application.internal.TaxDocumentService.Doc;
import za.co.handyflow.platform.accountant.application.internal.TaxDocumentService.Settings;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** VAT tax invoices and credit notes. Switched off until the practice confirms its VAT registration and the rules are approved. */
@RestController
@RequestMapping("/api/v1/accountant")
@RequiredArgsConstructor
@Tag(name = "Accountant - tax invoices")
public class AccountantTaxDocumentController {

    private final TaxDocumentService docs;

    public record SettingsRequest(boolean vatRegistered, boolean enabled, String confirmationNote) {}
    public record CreditRequest(BigDecimal subtotal, BigDecimal vatAmount, String reason) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(String m, T body) { return ResponseEntity.ok(ApiResponse.success(m, body)); }

    @GetMapping("/billing-settings")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Whether tax invoices are on, and what is still missing before they can be")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        return ok("Success", docs.settings(TenantContext.getTenantIdAsObject(), LocalDate.now()));
    }

    @PutMapping("/billing-settings")
    @PreAuthorize("hasAuthority('ACCOUNTANT_BILLING_CONFIG')")
    @Operation(summary = "Confirm VAT registration and switch tax invoices on or off. Refused while the VAT number or approved rules are missing")
    public ResponseEntity<ApiResponse<Settings>> update(@RequestBody SettingsRequest r) {
        return ok("Saved", docs.update(TenantContext.getTenantIdAsObject(), r.vatRegistered(), r.enabled(), r.confirmationNote(),
                TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @GetMapping("/clients/{clientId}/tax-documents")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Tax invoices and credit notes issued to a client")
    public ResponseEntity<ApiResponse<List<Doc>>> forClient(@PathVariable UUID clientId) {
        return ok("Success", docs.forClient(TenantContext.getTenantIdAsObject(), clientId));
    }

    @PostMapping("/fee-notes/{feeNoteId}/tax-invoice")
    @PreAuthorize("hasAuthority('ACCOUNTANT_TAX_INVOICE_ISSUE')")
    @Operation(summary = "Issue a VAT tax invoice from a fee note. Does not post to the ledger again; the fee note already did")
    public ResponseEntity<ApiResponse<Doc>> issue(@PathVariable UUID feeNoteId) {
        return ok("Tax invoice issued", docs.issueFromFeeNote(TenantContext.getTenantIdAsObject(), feeNoteId, TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PostMapping("/tax-invoices/{invoiceId}/credit-note")
    @PreAuthorize("hasAuthority('ACCOUNTANT_TAX_INVOICE_ISSUE')")
    @Operation(summary = "Issue a credit note against a tax invoice. Recorded and numbered; not yet posted to the ledger or applied to the fee note")
    public ResponseEntity<ApiResponse<Doc>> credit(@PathVariable UUID invoiceId, @RequestBody CreditRequest r) {
        return ok("Credit note issued", docs.issueCreditNote(TenantContext.getTenantIdAsObject(), invoiceId, r.subtotal(), r.vatAmount(), r.reason(),
                TenantContext.getCurrentUserId(), LocalDate.now()));
    }
}
