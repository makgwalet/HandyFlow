// invoicing/api/InvoiceController.java

package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceComposeService;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceListRules;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceListService;
import za.co.handyflow.platform.invoicing.application.internal.InvoicePdfService;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceQueryService;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceService;
import za.co.handyflow.platform.invoicing.dto.InvoiceDocumentRequest;
import za.co.handyflow.platform.invoicing.dto.InvoiceResponse;
import za.co.handyflow.platform.invoicing.dto.InvoiceSentResponse;
import za.co.handyflow.platform.invoicing.dto.RecordPaymentRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing/invoices")
@RequiredArgsConstructor
@Tag(name = "Invoicing - Invoices", description = "Invoice management and PDF generation")
public class InvoiceController {

    private final InvoiceQueryService invoiceQueryService;
    private final InvoicePdfService   invoicePdfService;
    private final InvoiceService invoiceService;
    private final InvoiceComposeService invoiceComposeService;
    private final InvoiceListService invoiceListService;
    private final za.co.handyflow.platform.invoicing.application.internal.InvoiceApprovalService invoiceApprovalService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.invoicing.application.internal.BranchService branchService;

    @GetMapping
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "List invoices, optionally narrowed by status (a status name, OPEN or ALL), customer, dates (issue date, or created date for a draft) or text (number, title, reference, walk-in name)")
    public ResponseEntity<ApiResponse<Page<InvoiceResponse>>> getInvoices(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) java.util.UUID customerId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var allowed = branchService == null ? java.util.List.<UUID>of() : branchService.allowedBranchIds(tenantId, TenantContext.getCurrentUserId());
        var filter = new InvoiceListRules.Filter(status, customerId, from, to, q, allowed.isEmpty() ? null : allowed);
        try {
            return ResponseEntity.ok(ApiResponse.success(filter.isEmpty()
                    ? invoiceQueryService.getInvoices(tenantId, pageable)
                    : invoiceListService.list(tenantId, filter, pageable)));
        } catch (IllegalArgumentException e) {
            throw new za.co.handyflow.platform.shared.HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "INVALID_FILTER");
        }
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Headline totals over every invoice: counts per status, outstanding, overdue, collected and billed")
    public ResponseEntity<ApiResponse<InvoiceListRules.Summary>> summary() {
        return ResponseEntity.ok(ApiResponse.success(invoiceListService.summary(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Create a draft invoice directly, with its line items, without a quote")
    public ResponseEntity<ApiResponse<InvoiceResponse>> createInvoice(@Valid @RequestBody InvoiceDocumentRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Invoice created",
                invoiceComposeService.create(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Replace a draft invoice's details and line items in one save")
    public ResponseEntity<ApiResponse<InvoiceResponse>> updateDraft(@PathVariable UUID id,
                                                                    @Valid @RequestBody InvoiceDocumentRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Invoice updated",
                invoiceComposeService.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/{id}/send")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Email the invoice PDF to the client (also resends)")
    public ResponseEntity<ApiResponse<InvoiceSentResponse>> sendInvoice(@PathVariable UUID id) {
        var sent = invoiceComposeService.send(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Invoice emailed to " + sent.sentTo(), sent));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Get invoice by ID")
    public ResponseEntity<ApiResponse<InvoiceResponse>> getInvoice(
            @PathVariable UUID id
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        if (branchService != null) branchService.requireAccess(tenantId, TenantContext.getCurrentUserId(), "invoices", id, "Invoice");
        return ResponseEntity.ok(ApiResponse.success(
                invoiceQueryService.getInvoice(tenantId, id)
        ));
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Download VAT-compliant PDF invoice")
    public ResponseEntity<byte[]> downloadPdf(@PathVariable UUID id) {
        var tenantId = TenantContext.getTenantIdAsObject();
        byte[] pdf = invoicePdfService.generateInvoicePdf(id, tenantId);

        // Fetch invoice number for filename
        var invoice = invoiceQueryService.getInvoice(tenantId, id);
        String filename = invoice.invoiceNumber() + ".pdf";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    @GetMapping(value = "/{id}/preview", produces = "text/html;charset=UTF-8")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The invoice page as HTML, for the preview pane")
    public ResponseEntity<String> preview(@PathVariable UUID id) {
        return DocumentHtmlResponse.of(invoicePdfService.generateInvoiceHtml(id, TenantContext.getTenantIdAsObject()));
    }

    @PostMapping("/{id}/issue")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Mark a draft invoice as issued — sets issuedAt timestamp")
    public ResponseEntity<ApiResponse<InvoiceResponse>> issueInvoice(
            @PathVariable UUID id) {
        var outcome = invoiceApprovalService.issue(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(outcome.message(), outcome.invoice()));
    }

    @PostMapping("/{id}/payments")
    @PreAuthorize("hasAuthority('INVOICE_PAYMENT')")
    @Operation(summary = "Record a payment against this invoice; anything above what it owes stays on the customer's account as credit")
    public ResponseEntity<ApiResponse<InvoiceResponse>> recordPayment(
            @PathVariable UUID id,
            @Valid @RequestBody RecordPaymentRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Payment recorded",
                invoiceService.recordPayment(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }
}