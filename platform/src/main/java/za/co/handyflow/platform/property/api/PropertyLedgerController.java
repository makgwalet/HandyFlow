package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.BillingRunService;
import za.co.handyflow.platform.property.application.internal.LedgerService;
import za.co.handyflow.platform.property.dto.LedgerDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The lease ledger, billing runs, arrears and settings (PR-2). Reads need PROPERTY_READ, changes PROPERTY_MANAGE, settings PROPERTY_ADMIN. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property ledger", description = "Charges, receipts, credits, billing runs and arrears")
public class PropertyLedgerController {

    private final LedgerService ledger;
    private final BillingRunService billing;
    private final za.co.handyflow.platform.property.application.internal.PropertyGovernanceService governance;
    static final String APPROVAL_NOTE = "a second person must approve before it is done";
    private final FeatureGuard featureGuard;

    private TenantId tenant() { return TenantContext.getTenantIdAsObject(); }

    private UUID user() {
        try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; }
    }

    @GetMapping("/leases/{id}/ledger")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "The lease ledger with a running balance")
    public ResponseEntity<ApiResponse<LedgerResponse>> getLedger(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(ledger.ledger(tenant(), id)));
    }

    @PostMapping("/leases/{id}/receipts")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Record money received; it pays the named charge first, then the oldest debt")
    public ResponseEntity<ApiResponse<ReceiptResult>> receipt(@PathVariable UUID id, @Valid @RequestBody ReceiptRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Receipt recorded",
                ledger.receive(tenant(), id, r.amount(), r.paidDate(), r.method(), r.reference(), r.bankAccountId(), r.chargeId(), user())));
    }

    @PostMapping("/leases/{id}/charges")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Raise a one-off charge (excluding VAT)")
    public ResponseEntity<ApiResponse<UUID>> charge(@PathVariable UUID id, @Valid @RequestBody ChargeRequest r) {
        featureGuard.requireModule("property");
        UUID txId = ledger.postCharge(tenant(), ledger.lease(tenant(), id), r.chargeType(), r.description().trim(), null, null, r.dueDate(),
                r.amount(), r.vatTreatment() == null || r.vatTreatment().isBlank() ? null : r.vatTreatment().trim().toUpperCase(), null, user(), null);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Charge raised", txId));
    }

    @PostMapping("/leases/{id}/credits")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Credit (waive or write off) part or all of a charge, with a reason")
    public ResponseEntity<ApiResponse<UUID>> credit(@PathVariable UUID id, @Valid @RequestBody CreditRequest r) {
        featureGuard.requireModule("property");
        UUID approval = governance.gateWaiver(tenant(), id, r, user());
        if (approval != null) return ResponseEntity.accepted().body(ApiResponse.success("Sent for approval: " + APPROVAL_NOTE, approval));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Credit recorded",
                ledger.credit(tenant(), id, r.chargeId(), r.amount(), r.reason().trim(), user())));
    }

    @PostMapping("/leases/{id}/transactions/{txId}/reverse")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Reverse a receipt, credit or unpaid charge, with a reason")
    public ResponseEntity<ApiResponse<UUID>> reverse(@PathVariable UUID id, @PathVariable UUID txId, @Valid @RequestBody ReverseRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Reversed", ledger.reverse(tenant(), id, txId, r.reason().trim(), user())));
    }

    @GetMapping("/leases/{id}/terms")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<TermResponse>>> terms(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(ledger.termHistory(tenant(), id)));
    }

    @GetMapping("/leases/{id}/recurring-charges")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<RecurringChargeResponse>>> recurring(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(ledger.recurring(tenant(), id)));
    }

    @PostMapping("/leases/{id}/recurring-charges")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<RecurringChargeResponse>> addRecurring(@PathVariable UUID id, @Valid @RequestBody RecurringChargeRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Recurring charge added", ledger.addRecurring(tenant(), id, r)));
    }

    @DeleteMapping("/leases/{id}/recurring-charges/{chargeId}")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Stop a recurring charge (it keeps its history)")
    public ResponseEntity<ApiResponse<Void>> stopRecurring(@PathVariable UUID id, @PathVariable UUID chargeId) {
        featureGuard.requireModule("property");
        ledger.stopRecurring(tenant(), id, chargeId);
        return ResponseEntity.ok(ApiResponse.success("Stopped", null));
    }

    @GetMapping("/billing/preview")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "Every line the billing run would raise for the month")
    public ResponseEntity<ApiResponse<BillingPreview>> preview(@RequestParam int year, @RequestParam int month) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(billing.preview(tenant(), year, month)));
    }

    @PostMapping("/billing/run")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Raise the month's charges. Safe to repeat: only missing charges are raised")
    public ResponseEntity<ApiResponse<BillingRunResponse>> run(@RequestParam int year, @RequestParam int month) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Billing run finished", billing.post(tenant(), year, month, user())));
    }

    @GetMapping("/billing/runs")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<BillingRunResponse>>> runs() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(billing.history(tenant())));
    }

    @GetMapping("/arrears")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "Leases with overdue charges, worst first. Charges not yet due are not arrears")
    public ResponseEntity<ApiResponse<List<ArrearsRow>>> arrears() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(ledger.arrears(tenant(), LocalDate.now())));
    }

    @GetMapping("/reports/reconciliation")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "Ledger charges, receipts, credits and VAT per month, to agree to the general ledger")
    public ResponseEntity<ApiResponse<List<ReconciliationRow>>> reconciliation(@RequestParam(required = false) Integer year) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(ledger.reconciliation(tenant(), year != null ? year : LocalDate.now().getYear())));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<SettingsResponse>> settings() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(ledger.settings(tenant())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<SettingsResponse>> saveSettings(@Valid @RequestBody SettingsRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Settings saved", ledger.saveSettings(tenant(), r)));
    }
}
