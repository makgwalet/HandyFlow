package za.co.handyflow.platform.trainingprovider.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accounting.application.InvoicePayments;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.trainingprovider.application.internal.TrainProvBillingService;
import za.co.handyflow.platform.trainingprovider.application.internal.TrainProvClientService;
import za.co.handyflow.platform.trainingprovider.application.internal.TrainProvPdfService;
import za.co.handyflow.platform.trainingprovider.domain.model.TrainProvClient;
import za.co.handyflow.platform.trainingprovider.domain.model.TrainProvInvoice;
import za.co.handyflow.platform.trainingprovider.dto.GenerateInvoiceRequest;
import za.co.handyflow.platform.trainingprovider.dto.InvoiceResponse;
import za.co.handyflow.platform.trainingprovider.dto.RecordPaymentRequest;

import java.util.UUID;

/**
 * Financial-commit-point gating: generating an invoice and recording a
 * payment are ADMIN-only — same "financial commit point needs a bigger
 * permission than day-to-day case work" convention
 * WhseBillingController/CollAgencyTrustController already establish
 * for this codebase.
 */
@RestController
@RequestMapping("/api/v1/training-provider")
@RequiredArgsConstructor
@Tag(name = "Training Provider - Billing", description = "Per-client invoicing for delegate training")
public class TrainProvBillingController {

    private final TrainProvBillingService billingService;
    private final TrainProvClientService clientService;
    private final TrainProvPdfService pdfService;
    private final JdbcTemplate jdbc;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/invoices")
    @PreAuthorize("hasAnyAuthority('TRAININGPROVIDER_READ','TRAININGPROVIDER_MANAGE','TRAININGPROVIDER_ADMIN')")
    public ResponseEntity<ApiResponse<Page<InvoiceResponse>>> list(
            @PathVariable UUID clientId, @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("trainingprovider");
        return ResponseEntity.ok(ApiResponse.success(
                billingService.list(TenantContext.getTenantIdAsObject(), clientId, pageable).map(this::toResponse)));
    }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAnyAuthority('TRAININGPROVIDER_READ','TRAININGPROVIDER_MANAGE','TRAININGPROVIDER_ADMIN')")
    public ResponseEntity<ApiResponse<InvoiceResponse>> get(@PathVariable UUID id) {
        featureGuard.requireModule("trainingprovider");
        return ResponseEntity.ok(ApiResponse.success(toResponse(billingService.get(TenantContext.getTenantIdAsObject(), id))));
    }

    @PostMapping("/clients/{clientId}/invoices/generate")
    @PreAuthorize("hasAuthority('TRAININGPROVIDER_ADMIN')")
    @Operation(summary = "Generate an invoice covering every not-yet-invoiced billable enrollment for this client — ADMIN only")
    public ResponseEntity<ApiResponse<InvoiceResponse>> generate(@PathVariable UUID clientId, @Valid @RequestBody GenerateInvoiceRequest req) {
        featureGuard.requireModule("trainingprovider");
        TrainProvInvoice invoice = billingService.generateInvoice(TenantContext.getTenantIdAsObject(), clientId, req.periodEnd(), req.lowerVat());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Invoice generated", toResponse(invoice)));
    }

    @PostMapping("/invoices/{id}/send")
    @PreAuthorize("hasAnyAuthority('TRAININGPROVIDER_MANAGE','TRAININGPROVIDER_ADMIN')")
    public ResponseEntity<ApiResponse<InvoiceResponse>> markSent(@PathVariable UUID id) {
        featureGuard.requireModule("trainingprovider");
        return ResponseEntity.ok(ApiResponse.success(toResponse(billingService.markSent(TenantContext.getTenantIdAsObject(), id))));
    }

    @PostMapping("/invoices/{id}/payments")
    @PreAuthorize("hasAuthority('TRAININGPROVIDER_ADMIN')")
    @Operation(summary = "Record a payment against an invoice — ADMIN only")
    public ResponseEntity<ApiResponse<InvoiceResponse>> recordPayment(@PathVariable UUID id, @Valid @RequestBody RecordPaymentRequest req) {
        featureGuard.requireModule("trainingprovider");
        return ResponseEntity.ok(ApiResponse.success("Payment recorded",
                toResponse(billingService.recordPayment(TenantContext.getTenantIdAsObject(), id, req.received(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()))));
    }

    public record ReversePaymentRequest(String reason) {}
    public record PostPaymentRequest(UUID bankAccountId) {}

    @GetMapping("/invoices/{id}/payments")
    @PreAuthorize("hasAuthority('TRAININGPROVIDER_ADMIN')")
    @Operation(summary = "The payments on an invoice, whether each reached the ledger, and the bank accounts to choose from")
    public ResponseEntity<ApiResponse<InvoicePayments.Overview>> payments(@PathVariable UUID id) {
        featureGuard.requireModule("trainingprovider");
        return ResponseEntity.ok(ApiResponse.success(billingService.payments(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/invoices/{id}/payments/{paymentId}/post")
    @PreAuthorize("hasAuthority('TRAININGPROVIDER_ADMIN')")
    @Operation(summary = "Try again to post a payment that is in posting problems, with a bank account when it had none")
    public ResponseEntity<ApiResponse<InvoicePayments.Overview>> postPayment(@PathVariable UUID id, @PathVariable UUID paymentId, @RequestBody PostPaymentRequest request) {
        featureGuard.requireModule("trainingprovider");
        billingService.postPaymentAgain(TenantContext.getTenantIdAsObject(), id, paymentId, request.bankAccountId());
        return ResponseEntity.ok(ApiResponse.success("Tried again", billingService.payments(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/invoices/{id}/payments/{paymentId}/reverse")
    @PreAuthorize("hasAuthority('TRAININGPROVIDER_ADMIN')")
    @Operation(summary = "Reverse a payment, with a reason. Above the limit it waits for a second person")
    public ResponseEntity<ApiResponse<InvoiceResponse>> reversePayment(@PathVariable UUID id, @PathVariable UUID paymentId, @RequestBody ReversePaymentRequest request) {
        featureGuard.requireModule("trainingprovider");
        return ResponseEntity.ok(ApiResponse.success(toResponse(billingService.reversePayment(TenantContext.getTenantIdAsObject(), id, paymentId, request.reason(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()))));
    }

    @PostMapping("/invoices/{id}/payments/{paymentId}/reversal/approve")
    @PreAuthorize("hasAuthority('TRAININGPROVIDER_ADMIN')")
    @Operation(summary = "Approve a reversal that somebody else asked for")
    public ResponseEntity<ApiResponse<InvoiceResponse>> approveReversal(@PathVariable UUID id, @PathVariable UUID paymentId) {
        featureGuard.requireModule("trainingprovider");
        return ResponseEntity.ok(ApiResponse.success("Payment reversed", toResponse(billingService.approveReversal(TenantContext.getTenantIdAsObject(), id, paymentId, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()))));
    }

    @PostMapping("/invoices/{id}/payments/{paymentId}/reversal/decline")
    @PreAuthorize("hasAuthority('TRAININGPROVIDER_ADMIN')")
    @Operation(summary = "Decline a reversal, or take your own request back. The payment stays")
    public ResponseEntity<ApiResponse<Void>> declineReversal(@PathVariable UUID id, @PathVariable UUID paymentId) {
        featureGuard.requireModule("trainingprovider");
        billingService.declineReversal(TenantContext.getTenantIdAsObject(), id, paymentId);
        return ResponseEntity.ok(ApiResponse.success("The payment stays", null));
    }

    @GetMapping("/invoices/{id}/pdf")
    @PreAuthorize("hasAnyAuthority('TRAININGPROVIDER_READ','TRAININGPROVIDER_MANAGE','TRAININGPROVIDER_ADMIN')")
    public ResponseEntity<byte[]> downloadInvoicePdf(@PathVariable UUID id) {
        featureGuard.requireModule("trainingprovider");
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        TrainProvInvoice invoice = billingService.get(tenantId, id);
        TrainProvClient client = clientService.get(tenantId, invoice.getClientId());
        byte[] pdf = pdfService.generateInvoice(invoice, client, fetchProviderName(tenantId), vatNumber(tenantId));
        return ResponseEntity.ok()
                .header("Content-Type", "application/pdf")
                .header("Content-Disposition", "attachment; filename=\"" + invoice.getInvoiceNumber() + ".pdf\"")
                .body(pdf);
    }

    private String vatNumber(TenantId tenantId) {
        var v = jdbc.queryForList("SELECT vat_number FROM tenants WHERE id = ? AND vat_number <> ''", String.class, tenantId.getValue());
        return v == null || v.isEmpty() ? null : v.get(0);
    }

    private String fetchProviderName(TenantId tenantId) {
        try {
            var row = jdbc.queryForMap("SELECT name FROM tenants WHERE id = ?", tenantId.getValue());
            Object name = row.get("name");
            return name != null ? name.toString() : "HandyFlow Training Provider";
        } catch (Exception e) {
            return "HandyFlow Training Provider";
        }
    }

    private InvoiceResponse toResponse(TrainProvInvoice i) {
        return new InvoiceResponse(i.getId(), i.getClientId(), i.getInvoiceNumber(), i.getPeriodStart(), i.getPeriodEnd(),
                i.getIssueDate(), i.getDueDate(), i.getDelegateCount(), i.getSubtotal(), i.getVatAmount(), i.getTotal(),
                i.getAmountPaid(), i.balance(), i.getStatus(), i.getCreatedAt(), i.getVatType(), i.getVatRate(), i.getVatReason());
    }
}
