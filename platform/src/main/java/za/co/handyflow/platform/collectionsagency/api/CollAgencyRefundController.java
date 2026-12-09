package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyRefundService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyRefundService.RefundRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Refund of an overpayment to the debtor: request, approve (with the bank payment reference) or decline. Always needs a second person unless self-approval is allowed in the trust settings. */
@RestController
@RequestMapping("/api/v1/collections-agency")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Overpayment refunds")
public class CollAgencyRefundController {

    private final CollAgencyRefundService service;
    private final FeatureGuard featureGuard;

    public record RequestBody(BigDecimal amount, String reason) {}
    public record ApproveBody(String paymentReference, String selfApprovalReason) {}
    public record NoteBody(String note) {}

    @PostMapping("/debtor-accounts/{debtorAccountId}/refund-requests")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Ask to refund money a debtor paid above what they owed. Cannot exceed the overpaid amount or what the client's trust balance holds")
    public ResponseEntity<ApiResponse<RefundRequest>> request(@PathVariable UUID debtorAccountId, @org.springframework.web.bind.annotation.RequestBody RequestBody b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Refund requested",
                service.request(TenantContext.getTenantIdAsObject(), debtorAccountId, b.amount(), b.reason(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/debtor-accounts/{debtorAccountId}/refund-requests")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<RefundRequest>>> forDebtor(@PathVariable UUID debtorAccountId) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.forDebtor(TenantContext.getTenantIdAsObject(), debtorAccountId)));
    }

    @GetMapping("/refund-requests/pending")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<RefundRequest>>> pending() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.pending(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/refund-requests/{id}/approve")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Approve the refund and record the bank payment reference. Writes a REFUND row to the trust ledger; moves no money")
    public ResponseEntity<ApiResponse<RefundRequest>> approve(@PathVariable UUID id, @org.springframework.web.bind.annotation.RequestBody ApproveBody b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Refund approved",
                service.approve(TenantContext.getTenantIdAsObject(), id, b.paymentReference(), b.selfApprovalReason(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/refund-requests/{id}/reject")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RefundRequest>> reject(@PathVariable UUID id, @org.springframework.web.bind.annotation.RequestBody NoteBody b) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Refund declined", service.reject(TenantContext.getTenantIdAsObject(), id, b.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/refund-requests/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RefundRequest>> cancel(@PathVariable UUID id) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Refund withdrawn", service.cancel(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
