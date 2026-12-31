package za.co.handyflow.platform.bookkeeping.api;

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
import za.co.handyflow.platform.accounting.application.InvoicePayments;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkBillingService;
import za.co.handyflow.platform.bookkeeping.application.internal.BkDebtorsService;
import za.co.handyflow.platform.bookkeeping.application.internal.BkProfitRules;
import za.co.handyflow.platform.bookkeeping.application.internal.BkProfitabilityService;
import za.co.handyflow.platform.bookkeeping.application.internal.BkPdfService;
import za.co.handyflow.platform.bookkeeping.dto.BkInvoiceResponse;
import za.co.handyflow.platform.bookkeeping.dto.GenerateBkInvoiceRequest;
import za.co.handyflow.platform.bookkeeping.dto.RecordBkPaymentRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/**
 * Invoicing/billing — financially-critical operations (generating an
 * invoice, sending it, recording a payment) are ADMIN-only, matching this
 * codebase's own established convention for every other provider module's
 * billing controller (FmBillingController, TrainProvBillingController).
 * Reads remain open to READ/MANAGE/ADMIN.
 */
@RestController
@RequestMapping("/api/v1/bookkeeping")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - Billing", description = "Client invoicing, driven by service agreement type or billable time entries")
public class BkBillingController {

    private final BkBillingService billingService;
    private final BkPdfService pdfService;
    private final BkDebtorsService debtorsService;
    private final BkProfitabilityService profitabilityService;
    private final FeatureGuard featureGuard;

    @GetMapping("/invoices")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<Page<BkInvoiceResponse>>> getInvoices(
            @RequestParam UUID clientId, @PageableDefault(size = 20) Pageable pageable) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(
                billingService.getInvoices(TenantContext.getTenantIdAsObject(), clientId, pageable)));
    }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkInvoiceResponse>> getInvoice(@PathVariable UUID id) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(billingService.getInvoice(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping(value = "/invoices/{id}/invoice.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Printable client invoice")
    public ResponseEntity<byte[]> downloadInvoice(@PathVariable UUID id) {
        featureGuard.requireModule("bookkeeping");
        byte[] pdf = pdfService.generateInvoicePdf(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"invoice.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping(value = "/clients/{clientId}/periods/{periodId}/trial-balance.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Trial balance for one client/period")
    public ResponseEntity<byte[]> downloadTrialBalance(@PathVariable UUID clientId, @PathVariable UUID periodId) {
        featureGuard.requireModule("bookkeeping");
        byte[] pdf = pdfService.generateTrialBalancePdf(TenantContext.getTenantIdAsObject(), clientId, periodId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"trial-balance.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping("/debtors")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "What clients owe the practice, by how late it is")
    public ResponseEntity<ApiResponse<BkDebtorsService.Report>> debtors() {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(debtorsService.report(TenantContext.getTenantIdAsObject(), java.time.LocalDate.now())));
    }

    @GetMapping("/profitability")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_ADMIN','BOOKKEEPING_BILLING')")
    @Operation(summary = "Hours, billed, unbilled and written-off time and invoiced revenue per client. Revenue and effort, not profit: no staff costs are held.")
    public ResponseEntity<ApiResponse<BkProfitabilityService.Report>> profitability(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        featureGuard.requireModule("bookkeeping");
        java.time.LocalDate end = to == null ? java.time.LocalDate.now() : to;
        java.time.LocalDate start = from == null ? end.minusDays(BkProfitRules.DEFAULT_DAYS) : from;
        return ResponseEntity.ok(ApiResponse.success(profitabilityService.report(TenantContext.getTenantIdAsObject(), start, end)));
    }

    @PostMapping("/clients/{clientId}/invoices/generate")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Generate a client invoice for a billing period — ADMIN-only, financially-critical")
    public ResponseEntity<ApiResponse<BkInvoiceResponse>> generateInvoice(
            @PathVariable UUID clientId, @Valid @RequestBody GenerateBkInvoiceRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Invoice generated",
                billingService.generateInvoice(TenantContext.getTenantIdAsObject(), clientId, request.periodStart(), request.periodEnd(), request.lowerVat())));
    }

    @PostMapping("/invoices/{id}/send")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkInvoiceResponse>> sendInvoice(@PathVariable UUID id) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Invoice sent",
                billingService.sendInvoice(TenantContext.getTenantIdAsObject(), id)));
    }

    public record VoidRequest(String reason) {}

    @PostMapping("/invoices/{id}/void")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Void an invoice raised by mistake: only one with no payment on it. Posts an opposite entry to Accounting and gives the billed time back. A reason is required.")
    public ResponseEntity<ApiResponse<BkBillingService.VoidResult>> voidInvoice(@PathVariable UUID id, @RequestBody VoidRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Invoice voided",
                billingService.voidInvoice(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), request.reason())));
    }

    @PostMapping("/invoices/{id}/payments")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Record a payment against an invoice — ADMIN-only, financially-critical")
    public ResponseEntity<ApiResponse<BkInvoiceResponse>> recordPayment(
            @PathVariable UUID id, @Valid @RequestBody RecordBkPaymentRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Payment recorded",
                billingService.recordPayment(TenantContext.getTenantIdAsObject(), id, request.received(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    public record ReversePaymentRequest(String reason) {}
    public record PostPaymentRequest(UUID bankAccountId) {}

    @GetMapping("/invoices/{id}/payments")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    @Operation(summary = "The payments on an invoice, whether each reached the ledger, and the bank accounts to choose from")
    public ResponseEntity<ApiResponse<InvoicePayments.Overview>> payments(@PathVariable UUID id) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(billingService.payments(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/invoices/{id}/payments/{paymentId}/post")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Try again to post a payment that is in posting problems, with a bank account when it had none")
    public ResponseEntity<ApiResponse<InvoicePayments.Overview>> postPayment(@PathVariable UUID id, @PathVariable UUID paymentId, @RequestBody PostPaymentRequest request) {
        featureGuard.requireModule("bookkeeping");
        billingService.postPaymentAgain(TenantContext.getTenantIdAsObject(), id, paymentId, request.bankAccountId());
        return ResponseEntity.ok(ApiResponse.success("Tried again", billingService.payments(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/invoices/{id}/payments/{paymentId}/reverse")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Reverse a payment, with a reason. Above the limit it waits for a second person")
    public ResponseEntity<ApiResponse<BkInvoiceResponse>> reversePayment(@PathVariable UUID id, @PathVariable UUID paymentId, @RequestBody ReversePaymentRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(billingService.reversePayment(TenantContext.getTenantIdAsObject(), id, paymentId, request.reason(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/invoices/{id}/payments/{paymentId}/reversal/approve")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Approve a reversal that somebody else asked for")
    public ResponseEntity<ApiResponse<BkInvoiceResponse>> approveReversal(@PathVariable UUID id, @PathVariable UUID paymentId) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Payment reversed", billingService.approveReversal(TenantContext.getTenantIdAsObject(), id, paymentId, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/invoices/{id}/payments/{paymentId}/reversal/decline")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_BILLING','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Decline a reversal, or take your own request back. The payment stays")
    public ResponseEntity<ApiResponse<Void>> declineReversal(@PathVariable UUID id, @PathVariable UUID paymentId) {
        featureGuard.requireModule("bookkeeping");
        billingService.declineReversal(TenantContext.getTenantIdAsObject(), id, paymentId);
        return ResponseEntity.ok(ApiResponse.success("The payment stays", null));
    }
}
