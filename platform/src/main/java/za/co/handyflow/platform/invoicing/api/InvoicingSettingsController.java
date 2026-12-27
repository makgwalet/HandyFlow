package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.DocumentDefaultsService;
import za.co.handyflow.platform.invoicing.application.internal.NumberingSettingsService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/** Settings for invoices, quotes and credit notes that are not VAT, reminders or payment terms (those have their own). */
@RestController
@RequestMapping("/api/v1/invoicing/settings")
@RequiredArgsConstructor
public class InvoicingSettingsController {

    private final DocumentDefaultsService defaults;
    private final NumberingSettingsService numbering;

    public record DefaultsBody(String invoiceNotes, String quoteNotes) {}
    public record NumberingBody(@NotNull String typeCode, @NotNull Integer padding, @NotNull Boolean includeYear, Long nextNumber) {}

    @GetMapping("/documents")
    @PreAuthorize("hasAnyAuthority('SETTINGS_MANAGE', 'INVOICE_READ')")
    @Operation(summary = "The notes a new invoice and a new quote start with, for a branch or the company")
    public ResponseEntity<ApiResponse<DocumentDefaultsService.View>> documents(@RequestParam(required = false) java.util.UUID branchId) {
        return ResponseEntity.ok(ApiResponse.success(defaults.get(TenantContext.getTenantIdAsObject(), branchId)));
    }

    @PutMapping("/documents")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Change the notes a new invoice and a new quote start with. Blank removes a default")
    public ResponseEntity<ApiResponse<DocumentDefaultsService.View>> saveDocuments(@RequestBody @jakarta.validation.Valid DefaultsBody b) {
        return ResponseEntity.ok(ApiResponse.success("Document defaults saved",
                defaults.save(TenantContext.getTenantIdAsObject(), b.invoiceNotes(), b.quoteNotes(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/numbering")
    @PreAuthorize("hasAnyAuthority('SETTINGS_MANAGE', 'INVOICE_READ')")
    @Operation(summary = "How invoice, quote and credit note numbers look, and the next number of each")
    public ResponseEntity<ApiResponse<List<NumberingSettingsService.Row>>> numbering() {
        return ResponseEntity.ok(ApiResponse.success(numbering.view(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/numbering/{documentType}")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Change the code, digits, year and (upwards only) the next number of one series")
    public ResponseEntity<ApiResponse<NumberingSettingsService.Row>> saveNumbering(@PathVariable String documentType, @RequestBody @jakarta.validation.Valid NumberingBody b) {
        return ResponseEntity.ok(ApiResponse.success("Numbering saved", numbering.save(TenantContext.getTenantIdAsObject(), documentType.toUpperCase(java.util.Locale.ROOT),
                b.typeCode(), b.padding(), b.includeYear(), b.nextNumber(), TenantContext.getCurrentUserId())));
    }
}
