package za.co.handyflow.platform.billing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.invoicing.CardCollection;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.payments.Payments;
import za.co.handyflow.platform.shared.ApiResponse;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Card payments for HandyFlow staff: charge, refund with a second person, and what needs someone to look at it. */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Tag(name = "Admin Payments", description = "Card payments, refunds and payments to review")
public class AdminPaymentsController {

    /** @param amount empty = everything that can still be refunded */
    public record RefundRequest(BigDecimal amount, @Size(max = 500) String reason) {}

    public record NoteRequest(@Size(max = 500) String note) {}

    public record ChargeView(String reference, String status, String failure) {}

    private final Payments payments;
    private final CardCollection collection;

    @PostMapping("/invoices/{id}/charge")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Charge the company's saved card for the balance of a sent invoice")
    public ResponseEntity<ApiResponse<ChargeView>> charge(@PathVariable UUID id, Authentication auth) {
        Payments.Payment p = collection.charge(id, actor(auth));
        return ResponseEntity.ok(ApiResponse.success(new ChargeView(p.reference(), p.status(), p.failure())));
    }

    @GetMapping("/payments")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Card payments, newest first; for one invoice with ownerId")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) UUID ownerId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(ApiResponse.success(payments.payments(ownerId, page, size)));
    }

    @PostMapping("/payments/{id}/refunds")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Ask for a refund. Someone else approves it")
    public ResponseEntity<ApiResponse<UUID>> requestRefund(@PathVariable UUID id, @Valid @RequestBody RefundRequest req, Authentication auth) {
        Actor by = actor(auth);
        return ResponseEntity.status(201).body(ApiResponse.success("Refund requested", payments.requestRefund(id, req.amount(), req.reason(), by.id(), by.email())));
    }

    @GetMapping("/refunds/waiting")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Refunds that wait for a second person")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> refunds() { return ResponseEntity.ok(ApiResponse.success(payments.refundsWaiting())); }

    @PostMapping("/refunds/{id}/approve")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Approve a refund that somebody else asked for, and send it to the provider")
    public ResponseEntity<ApiResponse<String>> approve(@PathVariable UUID id, Authentication auth) { return decide(id, true, auth); }

    @PostMapping("/refunds/{id}/reject")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Reject a refund")
    public ResponseEntity<ApiResponse<String>> reject(@PathVariable UUID id, Authentication auth) { return decide(id, false, auth); }

    @GetMapping("/payment-reviews")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Payments and notifications that need someone to look at them")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> reviews() { return ResponseEntity.ok(ApiResponse.success(payments.reviews())); }

    @PostMapping("/payment-reviews/{id}/close")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Close one with a note of what was done. It moves no money")
    public ResponseEntity<ApiResponse<Void>> close(@PathVariable UUID id, @Valid @RequestBody NoteRequest req, Authentication auth) {
        Actor by = actor(auth);
        payments.closeReview(id, req.note(), by.id(), by.email());
        return ResponseEntity.ok(ApiResponse.success("Closed", null));
    }

    private ResponseEntity<ApiResponse<String>> decide(UUID id, boolean approve, Authentication auth) {
        Actor by = actor(auth);
        return ResponseEntity.ok(ApiResponse.success(payments.decideRefund(id, approve, by.id(), by.email())));
    }

    private static Actor actor(Authentication auth) {
        String email = auth.getDetails() instanceof Map<?, ?> m && m.get("email") != null ? m.get("email").toString() : "unknown-admin";
        return new Actor(UUID.fromString(auth.getPrincipal().toString()), email);
    }
}
