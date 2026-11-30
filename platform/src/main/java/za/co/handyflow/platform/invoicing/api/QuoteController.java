// invoicing/api/QuoteController.java

package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.invoicing.application.internal.QuoteComposeService;
import za.co.handyflow.platform.invoicing.application.internal.QuoteService;
import za.co.handyflow.platform.invoicing.application.internal.QuotePdfService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import za.co.handyflow.platform.invoicing.dto.AddLineItemRequest;
import za.co.handyflow.platform.invoicing.dto.CreateQuoteRequest;
import za.co.handyflow.platform.invoicing.dto.QuoteResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing/quotes")
@RequiredArgsConstructor
@Tag(name = "Invoicing - Quotes", description = "Quote management with 30-day auto-expiry")
public class QuoteController {

    private final QuoteService quoteService;
    private final QuoteComposeService quoteComposeService;
    private final QuotePdfService quotePdfService;
    private final FeatureGuard featureGuard;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.invoicing.application.internal.BranchService branchService;

    @GetMapping
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "List all quotes")
    public ResponseEntity<ApiResponse<Page<QuoteResponse>>> getQuotes(
            @PageableDefault(size = 20) Pageable pageable
    ) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        var allowed = branchService == null ? java.util.List.<UUID>of() : branchService.allowedBranchIds(tenantId, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(
                allowed.isEmpty() ? quoteService.getQuotes(tenantId, pageable) : quoteService.getQuotesInBranches(tenantId, allowed, pageable)
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Get quote by ID")
    public ResponseEntity<ApiResponse<QuoteResponse>> getQuote(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        if (branchService != null) branchService.requireAccess(tenantId, TenantContext.getCurrentUserId(), "quotes", id, "Quote");
        return ResponseEntity.ok(ApiResponse.success(
                quoteService.getQuote(tenantId, id)
        ));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Create a new quote")
    public ResponseEntity<ApiResponse<QuoteResponse>> createQuote(
            @Valid @RequestBody CreateQuoteRequest request
    ) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        var quote = quoteComposeService.create(tenantId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Quote created", quote));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Replace a draft quote's details and line items in one save")
    public ResponseEntity<ApiResponse<QuoteResponse>> updateDraft(
            @PathVariable UUID id,
            @Valid @RequestBody CreateQuoteRequest request
    ) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success("Quote updated", quoteComposeService.update(tenantId, id, request)));
    }

    @PostMapping("/{id}/line-items")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Add a line item to a quote")
    public ResponseEntity<ApiResponse<QuoteResponse>> addLineItem(
            @PathVariable UUID id,
            @Valid @RequestBody AddLineItemRequest request
    ) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        var quote = quoteService.addLineItem(tenantId, id, request);
        return ResponseEntity.ok(ApiResponse.success("Line item added", quote));
    }

    @PostMapping("/{id}/send")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Send quote to customer â€” starts 30-day expiry countdown")
    public ResponseEntity<ApiResponse<QuoteResponse>> sendQuote(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        var quote = quoteService.sendQuote(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success("Quote sent", quote));
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Accept a quote")
    public ResponseEntity<ApiResponse<QuoteResponse>> acceptQuote(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        var quote = quoteService.acceptQuote(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success("Quote accepted", quote));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Reject a sent quote")
    public ResponseEntity<ApiResponse<QuoteResponse>> rejectQuote(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success("Quote rejected", quoteService.rejectQuote(tenantId, id)));
    }

    @PostMapping("/{id}/convert-to-invoice")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Convert accepted quote to invoice")
    public ResponseEntity<ApiResponse<UUID>> convertToInvoice(@PathVariable UUID id, @RequestBody(required = false) PortionBody body) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        var invoiceId = quoteService.convertToInvoice(tenantId, id, body == null ? null : body.percent());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Invoice created", invoiceId));
    }

    /** Leave the body out to invoice the whole quote; send a percentage to invoice a deposit or a part. */
    public record PortionBody(java.math.BigDecimal percent) {}

    @GetMapping("/{id}/billing")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "How much of a quote has been invoiced, and the invoices made from it")
    public ResponseEntity<ApiResponse<QuoteService.QuoteBilling>> billing(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        return ResponseEntity.ok(ApiResponse.success(quoteService.billing(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Download quote as PDF — send to client for approval")
    public ResponseEntity<byte[]> downloadPdf(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        byte[] pdf = quotePdfService.generateQuotePdf(id, tenantId);
        var quote = quoteService.getQuote(tenantId, id);
        String filename = quote.quoteNumber() + ".pdf";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    @GetMapping(value = "/{id}/preview", produces = "text/html;charset=UTF-8")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The quote page as HTML, for the preview pane")
    public ResponseEntity<String> preview(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        return DocumentHtmlResponse.of(quotePdfService.generateQuoteHtml(id, TenantContext.getTenantIdAsObject()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('INVOICE_DELETE')")
    @Operation(summary = "Soft delete a draft quote")
    public ResponseEntity<ApiResponse<Void>> deleteQuote(@PathVariable UUID id) {
        featureGuard.requireModule("invoicing");
        var tenantId = TenantContext.getTenantIdAsObject();
        quoteService.softDeleteQuote(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success("Quote deleted", null));
    }
}

