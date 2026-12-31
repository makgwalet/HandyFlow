package za.co.handyflow.platform.billing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.billing.invoicing.SubscriptionInvoices;
import za.co.handyflow.platform.billing.invoicing.UsageCounting;
import za.co.handyflow.platform.shared.ApiResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
@Tag(name = "Admin Invoicing", description = "Generate, send and manage tenant invoices")
public class AdminInvoiceController {

    private final SubscriptionInvoices invoiceService;
    private final UsageCounting counting;

    // ── Invoice list ──────────────────────────────────────────────────────────

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "List all tenant invoices — filter by tenant slug or status")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getInvoices(
            @RequestParam(required = false) String tenantSlug,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                invoiceService.list(tenantSlug, status, page, size)));
    }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Get invoice detail")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getInvoice(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(invoiceService.get(id)));
    }

    @GetMapping("/invoices/{id}/pdf")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Download invoice PDF")
    public ResponseEntity<byte[]> getInvoicePdf(@PathVariable UUID id) {
        byte[] pdf = invoiceService.pdf(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"invoice-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    // ── Tenant-scoped invoice list ─────────────────────────────────────────────

    @GetMapping("/tenants/{slug}/invoices")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "List invoices for a specific tenant")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getTenantInvoices(
            @PathVariable String slug,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                invoiceService.list(slug, status, page, size)));
    }

    // ── Invoice actions ────────────────────────────────────────────────────────

    @PostMapping("/tenants/{slug}/invoices")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Generate a tax invoice for a tenant for the given period")
    public ResponseEntity<ApiResponse<Map<String, Object>>> generateInvoice(
            @PathVariable String slug,
            @RequestParam int year,
            @RequestParam int month) {
        Map<String, Object> inv = invoiceService.generate(slug, year, month, me());
        return ResponseEntity.status(201)
                .body(ApiResponse.success("Invoice generated", inv));
    }

    @PostMapping("/invoices/{id}/send")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Send invoice to tenant by email — moves status from DRAFT to SENT")
    public ResponseEntity<ApiResponse<Void>> sendInvoice(
            @PathVariable UUID id) {
        invoiceService.send(id, me());
        return ResponseEntity.ok(ApiResponse.success("Invoice sent", null));
    }

    @PostMapping("/invoices/{id}/mark-paid")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Mark the whole balance as paid — an overdue company is restored, whatever stage it reached")
    public ResponseEntity<ApiResponse<Void>> markPaid(
            @PathVariable UUID id) {
        invoiceService.markPaid(id, me());
        return ResponseEntity.ok(ApiResponse.success("Invoice marked as paid", null));
    }

    @PostMapping("/invoices/{id}/void")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Void an invoice — cannot be undone, and an invoice with a payment needs a credit note instead")
    public ResponseEntity<ApiResponse<Void>> voidInvoice(
            @PathVariable UUID id) {
        invoiceService.voidInvoice(id, me());
        return ResponseEntity.ok(ApiResponse.success("Invoice voided", null));
    }

    @PostMapping("/invoices/{id}/payments")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Record a payment, in full or in part. The same Idempotency-Key twice is one payment")
    public ResponseEntity<ApiResponse<Void>> recordPayment(@PathVariable UUID id, @RequestHeader(value = "Idempotency-Key", required = false) @Size(max = 100) String key,
                                                           @Valid @RequestBody PaymentRequest req) {
        invoiceService.pay(id, req.amount(), req.method(), req.reference(), req.receivedOn(), key, me());
        return ResponseEntity.ok(ApiResponse.success("Payment recorded", null));
    }

    @PostMapping("/invoices/{id}/credit-notes")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Ask for a credit note on an unpaid invoice. Someone else approves it")
    public ResponseEntity<ApiResponse<UUID>> requestCreditNote(@PathVariable UUID id, @Valid @RequestBody CreditRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Credit note requested", invoiceService.requestCredit(id, req.amountExVat(), req.reason(), me())));
    }

    @PostMapping("/credit-notes/{id}/{decision:approve|reject}")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Approve or reject a credit note that somebody else asked for")
    public ResponseEntity<ApiResponse<Void>> decideCreditNote(@PathVariable UUID id, @PathVariable String decision) {
        invoiceService.decideCredit(id, "approve".equals(decision), me());
        return ResponseEntity.ok(ApiResponse.success("Credit note " + ("approve".equals(decision) ? "approved" : "rejected"), null));
    }

    @PutMapping("/tenants/{slug}/active-workers")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Record how many field workers were active in a month; the next monthly invoice charges those above the included number")
    public ResponseEntity<ApiResponse<Void>> recordActiveWorkers(@PathVariable String slug, @Valid @RequestBody WorkersRequest req) {
        invoiceService.recordActiveWorkers(slug, YearMonth.parse(req.month()), req.count(), me());
        return ResponseEntity.ok(ApiResponse.success("Recorded", null));
    }

    @GetMapping("/billing/usage")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "What was counted for each company and module in a month, missing numbers first")
    public ResponseEntity<ApiResponse<List<UsageCounting.Reading>>> usage(@RequestParam YearMonth month) { return ResponseEntity.ok(ApiResponse.success(counting.list(month))); }

    @PutMapping("/tenants/{slug}/usage")
    @PreAuthorize("hasAuthority('ADMIN_INVOICE_MANAGE')")
    @Operation(summary = "Enter a number that could not be counted. Refused when it is on an invoice")
    public ResponseEntity<ApiResponse<Void>> enterUsage(@PathVariable String slug, @Valid @RequestBody UsageRequest r) {
        counting.enter(slug, r.moduleKey(), YearMonth.parse(r.month()), r.count(), me());
        return ResponseEntity.ok(ApiResponse.success("Recorded", null));
    }

    public record UsageRequest(@jakarta.validation.constraints.NotBlank @Size(max = 50) String moduleKey, @NotNull @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String month, @NotNull @jakarta.validation.constraints.PositiveOrZero Integer count) {}

    /** @param amount empty = the whole balance */
    public record PaymentRequest(BigDecimal amount, @Pattern(regexp = "EFT|CARD|DEBIT_ORDER|OTHER") String method, @Size(max = 100) String reference, LocalDate receivedOn) {}

    /** @param amountExVat empty = everything still owed */
    public record CreditRequest(BigDecimal amountExVat, @Size(max = 500) String reason) {}

    public record WorkersRequest(@NotNull @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String month, @NotNull Integer count) {}

    private Actor me() { return new Actor(getAdminId(), getAdminEmail()); }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private UUID getAdminId() {
        var auth = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        return UUID.fromString(auth.getPrincipal().toString());
    }

    @SuppressWarnings("unchecked")
    private String getAdminEmail() {
        var auth = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof java.util.Map) {
            var details = (java.util.Map<String, String>) auth.getDetails();
            String email = details.get("email");
            if (email != null && !email.isBlank()) return email;
        }
        return "unknown-admin";
    }
}
