package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyDocumentService;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.UUID;

/** Property PDFs (PR-4). All are read-only and need PROPERTY_READ. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property documents", description = "Statements, receipts, invoices, deposit statements, notices and the arrears report as PDFs")
public class PropertyDocumentController {

    private final PropertyDocumentService documents;
    private final FeatureGuard featureGuard;

    private TenantId tenant() { return TenantContext.getTenantIdAsObject(); }

    @GetMapping(value = "/leases/{id}/statement/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "The tenant's statement for a period (default: the last three months)")
    public ResponseEntity<byte[]> statement(@PathVariable UUID id,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("property");
        return pdf(documents.statementPdf(tenant(), id, from, to), "Statement");
    }

    @GetMapping(value = "/leases/{id}/receipts/{receiptId}/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> receipt(@PathVariable UUID id, @PathVariable UUID receiptId) {
        featureGuard.requireModule("property");
        return pdf(documents.receiptPdf(tenant(), id, receiptId), "Receipt");
    }

    @GetMapping(value = "/leases/{id}/charges/{chargeId}/invoice/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "The invoice for one charge (a tax invoice when VAT applies)")
    public ResponseEntity<byte[]> invoice(@PathVariable UUID id, @PathVariable UUID chargeId) {
        featureGuard.requireModule("property");
        return pdf(documents.invoicePdf(tenant(), id, chargeId), "Invoice");
    }

    @GetMapping(value = "/leases/{id}/deposit/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> deposit(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return pdf(documents.depositPdf(tenant(), id), "Deposit statement");
    }

    @GetMapping(value = "/leases/{id}/notices/{noticeId}/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> notice(@PathVariable UUID id, @PathVariable UUID noticeId) {
        featureGuard.requireModule("property");
        return pdf(documents.noticePdf(tenant(), id, noticeId), "Notice");
    }

    @GetMapping(value = "/reports/arrears/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> arrears() {
        featureGuard.requireModule("property");
        return pdf(documents.arrearsPdf(tenant()), "Arrears");
    }

    private static ResponseEntity<byte[]> pdf(byte[] bytes, String name) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + PropertyDocumentService.fileName(name, "") + "\"")
                .header("Content-Type", "application/pdf")
                .header("Cache-Control", "no-store")
                .body(bytes);
    }
}
