package za.co.handyflow.platform.fuel.api;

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
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fuel.application.internal.DeliveryReceiptPdfService;
import za.co.handyflow.platform.fuel.application.internal.FuelService;
import za.co.handyflow.platform.fuel.application.internal.FuelSupplierApprovalService;
import za.co.handyflow.platform.fuel.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * FIX: backlog 5.2 — every endpoint in this controller was gated on
 * generic USER_READ/USER_CREATE/USER_UPDATE instead of this module's
 * own FUEL_READ/FUEL_MANAGE, unlike every other reviewed module (AP,
 * CRM, HR, Creative). FUEL_READ/FUEL_MANAGE/FUEL_ADMIN already existed
 * in the permission catalogue — auto-generated for every module by
 * AdminLookupService.createModule() — they were simply never
 * referenced here. Given this module's core value proposition is
 * theft/leak detection via dip-reading reconciliation, anyone holding
 * the broadly-granted default USER_CREATE/USER_READ (not a fuel-specific
 * role) could previously record dip readings or dispatch fuel,
 * undermining the segregation-of-duties story the negative-variance
 * alert exists to support.
 * <p>
 * Two tiers only (FUEL_READ / FUEL_MANAGE), matching the backlog's own
 * fix_required text exactly — no FUEL_ADMIN tier introduced here. This
 * is a deliberate difference from 8.1 (Accounting), where the backlog
 * explicitly called out three specific hard-to-undo actions (post,
 * reverse, close VAT period) warranting a stricter gate; nothing in
 * this finding asks for that here, so it wasn't invented.
 * <p>
 * No new permission migration needed — FUEL_READ/FUEL_MANAGE already
 * exist and are already auto-granted to every tenant's ADMIN role by
 * the same createModule() mechanism confirmed for every other module's
 * triplet this session (POPIA_EXPORT, ACCOUNTING_MANAGE/ADMIN). This is
 * a pure @PreAuthorize correction.
 */
@RestController
@RequestMapping("/api/v1/fuel")
@RequiredArgsConstructor
@Tag(name = "Fuel & Logistics", description = "Fuel inventory, dispatch, deliveries and reconciliation")
public class FuelTankController {

    private final FuelService              fuelService;
    private final za.co.handyflow.platform.fuel.application.internal.FuelReceiptFreightService receiptFreightService;
    private final FuelSupplierApprovalService supplierApproval;
    private final FeatureGuard             featureGuard;
    private final za.co.handyflow.platform.fuel.application.internal.FuelPodPolicyService podPolicy;
    private final za.co.handyflow.platform.fuel.application.internal.FuelArrivalCheckService arrivalChecks;
    private final DeliveryReceiptPdfService receiptPdfService;
    private final za.co.handyflow.platform.fuel.application.internal.FuelScopeService scopeService;

    // ── Tanks ─────────────────────────────────────────────────────────────────

    @GetMapping("/tanks")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<List<TankResponse>>> getTanks() {
        featureGuard.requireModule("fuel");
        var tenant = TenantContext.getTenantIdAsObject();
        var all = fuelService.getTanks(tenant);
        var allowed = scopeService.allowedTankIds(tenant, userOrNull());
        return ResponseEntity.ok(ApiResponse.success(allowed == null ? all : all.stream().filter(t -> allowed.contains(t.id())).toList()));
    }

    private static java.util.UUID userOrNull() {
        String id = TenantContext.getUserId();
        if (id == null || TenantContext.isImpersonation()) return null;
        try { return java.util.UUID.fromString(id); } catch (IllegalArgumentException e) { return null; }
    }

    @GetMapping("/tanks/utilization-forecast")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    @Operation(summary = "Days-until-empty forecast for every active tank, based on recent dispatch usage")
    public ResponseEntity<ApiResponse<List<TankUtilizationForecastResponse>>> getUtilizationForecasts() {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getUtilizationForecasts(TenantContext.getTenantIdAsObject(), allowedTanks())));
    }

    @GetMapping("/tanks/{id}")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<TankResponse>> getTank(@PathVariable UUID id) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getTank(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/tanks")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<TankResponse>> createTank(
            @Valid @RequestBody CreateTankRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tank created",
                        fuelService.createTank(TenantContext.getTenantIdAsObject(), request)));
    }

    @PutMapping("/tanks/{id}")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<TankResponse>> updateTank(
            @PathVariable UUID id, @Valid @RequestBody UpdateTankRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Tank updated",
                fuelService.updateTank(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PostMapping("/tanks/{id}/deactivate")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<Void>> deactivateTank(@PathVariable UUID id) {
        featureGuard.requireModule("fuel");
        fuelService.deactivateTank(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/tanks/{id}/reorder-suggestion")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    @Operation(summary = "Pre-fill data for a 'Receive stock' reorder — suggested quantity and last supplier")
    public ResponseEntity<ApiResponse<ReorderSuggestionResponse>> getReorderSuggestion(@PathVariable UUID id) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getReorderSuggestion(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Suppliers ─────────────────────────────────────────────────────────────

    @GetMapping("/suppliers")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<List<SupplierResponse>>> getSuppliers() {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getSuppliers(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/suppliers")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<SupplierResponse>> createSupplier(
            @Valid @RequestBody CreateSupplierRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Supplier added",
                        supplierApproval.create(TenantContext.getTenantIdAsObject(), request, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/suppliers/{id}/approve")
    @PreAuthorize("hasAuthority('FUEL_SUPPLIER_APPROVE')")
    @Operation(summary = "Approve a supplier (not by the person who added it), or reinstate a suspended one")
    public ResponseEntity<ApiResponse<SupplierResponse>> approveSupplier(@PathVariable UUID id) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Supplier approved",
                supplierApproval.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/suppliers/{id}/suspend")
    @PreAuthorize("hasAuthority('FUEL_SUPPLIER_APPROVE')")
    @Operation(summary = "Suspend a supplier with a reason; no new orders can be raised or placed with them")
    public ResponseEntity<ApiResponse<SupplierResponse>> suspendSupplier(@PathVariable UUID id, @Valid @RequestBody FuelWholesaleDtos.ReasonRequest req) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Supplier suspended",
                supplierApproval.suspend(TenantContext.getTenantIdAsObject(), id, req.reason(), TenantContext.getCurrentUserId())));
    }

    // FIX: PUT instead of PATCH — avoids CORS preflight failures.
    // Was completely missing — SuppliersTab calls PUT /suppliers/{id}.
    @PutMapping("/suppliers/{id}")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    @Operation(summary = "Update an existing fuel supplier's contact details")
    public ResponseEntity<ApiResponse<SupplierResponse>> updateSupplier(
            @PathVariable UUID id,
            @Valid @RequestBody CreateSupplierRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Supplier updated",
                fuelService.updateSupplier(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @GetMapping("/suppliers/{id}/statement")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    @Operation(summary = "Download a supplier statement/receiving report PDF — defaults to the current calendar month")
    public ResponseEntity<byte[]> downloadSupplierStatement(
            @PathVariable UUID id,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        featureGuard.requireModule("fuel");
        byte[] pdf = fuelService.generateSupplierStatement(TenantContext.getTenantIdAsObject(), id, from, to);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"supplier-statement-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    // ── Receipts ──────────────────────────────────────────────────────────────

    @GetMapping("/receipts")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<Page<ReceiptResponse>>> getReceipts(
            @PageableDefault(size = 50) Pageable pageable, @RequestParam(required = false) String month) {
        featureGuard.requireModule("fuel");
        // Optional month (yyyy-MM, South African time): only that month's receipts, so an older month is not cut off by the latest-N limit.
        if (month != null && !month.isBlank()) {
            java.time.YearMonth m;
            try { m = java.time.YearMonth.parse(month.trim()); }
            catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException("Month must look like 2026-12."); }
            return ResponseEntity.ok(ApiResponse.success(
                    fuelService.getReceiptsInMonth(TenantContext.getTenantIdAsObject(), allowedTanks(), m, pageable)));
        }
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getReceipts(TenantContext.getTenantIdAsObject(), allowedTanks(), pageable)));
    }

    @PostMapping("/tanks/{id}/receive")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<ReceiptResponse>> receiveFuel(
            @PathVariable UUID id,
            @Valid @RequestBody ReceiveFuelRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Fuel received",
                        fuelService.receiveFuel(TenantContext.getTenantIdAsObject(), id, request)));
    }

    // ── Dispatches ────────────────────────────────────────────────────────────

    @GetMapping("/dispatches")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<Page<DispatchResponse>>> getDispatches(
            @PageableDefault(size = 50) Pageable pageable, @RequestParam(required = false) String month) {
        featureGuard.requireModule("fuel");
        // Optional month (yyyy-MM, South African time): only that month's dispatches, so an older month is not cut off by the latest-N limit.
        if (month != null && !month.isBlank()) {
            java.time.YearMonth m;
            try { m = java.time.YearMonth.parse(month.trim()); }
            catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException("Month must look like 2026-12."); }
            return ResponseEntity.ok(ApiResponse.success(
                    fuelService.getDispatchesInMonth(TenantContext.getTenantIdAsObject(), allowedTanks(), m, pageable)));
        }
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getDispatches(TenantContext.getTenantIdAsObject(), allowedTanks(), pageable)));
    }

    // FIX (P1 backlog): getDispatchApprovalStatus's own service-method
    // comment has the fuller context — every dispatch is already
    // submitted for review, but nothing ever exposed a way to see the
    // result. Returns null (not 404) when no review record exists —
    // e.g. auto-approved, no rule configured — so the frontend can
    // treat "no review needed" as a normal, expected state rather than
    // an error to handle.
    @GetMapping("/dispatches/{id}/approval-status")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.approvals.dto.ApprovalRequestResponse>> getDispatchApprovalStatus(
            @PathVariable UUID id) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getDispatchApprovalStatus(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/tanks/{id}/dispatch")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<DispatchResponse>> dispatchFuel(
            @PathVariable UUID id,
            @Valid @RequestBody DispatchFuelRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Fuel dispatched",
                        fuelService.dispatchFuel(TenantContext.getTenantIdAsObject(), id, request,
                                TenantContext.getCurrentUserId())));
    }

    // ── Dip Readings ──────────────────────────────────────────────────────────

    @GetMapping("/tanks/{id}/dip-readings")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<Page<DipReadingResponse>>> getDipReadings(
            @PathVariable UUID id,
            @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getDipReadings(TenantContext.getTenantIdAsObject(), id, pageable)));
    }

    // Audit E3: its own permission, apart from the one that dispenses fuel (FUEL_OPERATIONS_MANAGE). V1103 gave it to
    // every role that had FUEL_OPERATIONS_MANAGE, so nobody lost it; tenants then take it off the dispensing roles.
    // (Comment sits above the mapping: FuelEndpointSecurityTest reads the annotation lines that follow @PostMapping.)
    @PostMapping("/tanks/{id}/dip-readings")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_DIP_RECORD')")
    public ResponseEntity<ApiResponse<DipReadingResponse>> recordDipReading(
            @PathVariable UUID id,
            @Valid @RequestBody DipReadingRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Dip reading recorded",
                        fuelService.recordDipReading(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @GetMapping("/tanks/{id}/reconciliation-report")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    @Operation(summary = "Download a dip-reading reconciliation report PDF for a tank — defaults to the last 90 days")
    public ResponseEntity<byte[]> downloadReconciliationReport(
            @PathVariable UUID id,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        featureGuard.requireModule("fuel");
        byte[] pdf = fuelService.generateReconciliationReport(TenantContext.getTenantIdAsObject(), id, from, to);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"reconciliation-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    @GetMapping("/dispatches/usage-report")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    @Operation(summary = "Download a fuel usage report PDF grouped by vehicle/recipient — defaults to the current calendar month")
    public ResponseEntity<byte[]> downloadUsageReport(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        featureGuard.requireModule("fuel");
        byte[] pdf = fuelService.generateUsageReport(TenantContext.getTenantIdAsObject(), from, to, allowedTanks());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"fuel-usage-report.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    // FIX (fuel cost/margin engine, agreed design): gated on a separate
    // permission from FUEL_READ — margin reveals wholesale cost, which
    // the product owner explicitly wanted more restricted than ordinary
    // transaction visibility.
    @GetMapping("/margin-report")
    @PreAuthorize("hasAuthority('FUEL_MARGIN_READ')")
    @Operation(summary = "Fuel cost/margin report — defaults to the current calendar month",
            description = "Combines deliveries and dispatches. Internal (non-customer-billed) " +
                    "dispatches show cost but no revenue/margin, since there's no sale.")
    public ResponseEntity<ApiResponse<FuelMarginReportResponse>> getMarginReport(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.generateMarginReport(TenantContext.getTenantIdAsObject(), from, to, allowedTanks())));
    }

    // ── Deliveries ────────────────────────────────────────────────────────────

    @GetMapping("/deliveries")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<Page<DeliveryResponse>>> getDeliveries(
            @RequestParam(required = false) String status,
            @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(
                fuelService.getDeliveries(TenantContext.getTenantIdAsObject(), status, allowedTanks(), pageable)));
    }

    @PostMapping("/deliveries")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<DeliveryResponse>> scheduleDelivery(
            @Valid @RequestBody CreateDeliveryRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Delivery scheduled",
                        fuelService.scheduleDelivery(TenantContext.getTenantIdAsObject(), request)));
    }

    @PostMapping("/deliveries/{id}/complete")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<DeliveryResponse>> completeDelivery(
            @PathVariable UUID id,
            @Valid @RequestBody CompleteDeliveryRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Delivery completed",
                podPolicy.complete(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), id, request)));
    }

    @PostMapping("/deliveries/{id}/dispatch")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<DeliveryResponse>> dispatchDelivery(
            @PathVariable UUID id, @Valid @RequestBody DispatchDeliveryRequest request) {
        featureGuard.requireModule("fuel");
        arrivalChecks.requireEligibleToDispatch(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Delivery on its way",
                fuelService.dispatchDelivery(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PostMapping("/deliveries/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<DeliveryResponse>> cancelDelivery(@PathVariable UUID id) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Delivery cancelled",
                fuelService.cancelDelivery(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/deliveries/{id}/reverse")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<DeliveryResponse>> reverseDelivery(
            @PathVariable UUID id, @Valid @RequestBody ReverseRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Delivery reversed",
                fuelService.reverseDelivery(TenantContext.getTenantIdAsObject(), id, request,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/dispatches/{id}/reverse")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<DispatchResponse>> reverseDispatch(
            @PathVariable UUID id, @Valid @RequestBody ReverseRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Dispatch reversed",
                fuelService.reverseDispatch(TenantContext.getTenantIdAsObject(), id, request,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/receipts/{id}/reverse")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<ReceiptResponse>> reverseReceipt(
            @PathVariable UUID id, @Valid @RequestBody ReverseRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Receipt reversed",
                fuelService.reverseReceipt(TenantContext.getTenantIdAsObject(), id, request,
                        TenantContext.getCurrentUserId())));
    }

    /** Freight that arrives after the fuel was received. Moves the tank's cost only by the share that belongs to fuel still in the tank. */
    @PostMapping("/receipts/{id}/freight")
    @PreAuthorize("hasAnyAuthority('FUEL_MANAGE','FUEL_OPERATIONS_MANAGE')")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.fuel.dto.FreightAdjustmentDtos.ReceiptFreightView>> addFreight(
            @PathVariable UUID id, @Valid @RequestBody za.co.handyflow.platform.fuel.dto.FreightAdjustmentDtos.AddFreightRequest request) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success("Freight added",
                receiptFreightService.add(TenantContext.getTenantIdAsObject(), id, request, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/receipts/{id}/freight")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.fuel.dto.FreightAdjustmentDtos.ReceiptFreightView>> freightHistory(@PathVariable UUID id) {
        featureGuard.requireModule("fuel");
        return ResponseEntity.ok(ApiResponse.success(receiptFreightService.history(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/deliveries/{id}/receipt")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<byte[]> downloadReceipt(@PathVariable UUID id) {
        featureGuard.requireModule("fuel");
        byte[] pdf = receiptPdfService.generateReceipt(id, TenantContext.getTenantIdAsObject());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"FDR-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    /** The tanks a depot-limited user may see, or null when the signed-in user has no depot limit. */
    private java.util.Set<UUID> allowedTanks() {
        return scopeService.allowedTankIds(TenantContext.getTenantIdAsObject(), za.co.handyflow.platform.fuel.application.internal.FuelScopeService.currentUserOrNull());
    }
}
