package za.co.handyflow.platform.fleet.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fleet.application.internal.FleetCostReport;
import za.co.handyflow.platform.fleet.application.internal.FleetCostService;
import za.co.handyflow.platform.fleet.application.internal.FleetLogbookService;
import za.co.handyflow.platform.fleet.application.internal.FleetService;
import za.co.handyflow.platform.fleet.application.internal.OdometerCorrectionService;
import za.co.handyflow.platform.fleet.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.UserContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * FIX: backlog 1.7/12.1 — every endpoint in this controller and
 * DriverController was gated on generic USER_READ/USER_CREATE/
 * USER_UPDATE/USER_DELETE, same bug class as Fuel (5.2, fixed) and
 * Accounting (8.1, fixed) — notably including this exact module, whose
 * own cost-per-km calculation is what 5.1's Fuel reconciliation work
 * wired directly into, yet was never itself corrected.
 * <p>
 * Three tiers, matching 8.1's segregation-of-duties precedent exactly:
 * FLEET_READ for reads, FLEET_MANAGE for routine creates/updates,
 * FLEET_ADMIN for delete specifically (the one genuinely hard-to-undo
 * action here — deleting a vehicle or driver record, as opposed to
 * Fuel's flatter two-tier fix, which had no delete endpoints to
 * consider at all). No new permission migration needed —
 * FLEET_READ/FLEET_MANAGE/FLEET_ADMIN already exist, auto-generated and
 * auto-granted to every tenant's ADMIN role by the same
 * AdminLookupService.createModule() mechanism confirmed for every other
 * module's triplet.
 */
@RestController
@RequestMapping("/api/v1/fleet")
@RequiredArgsConstructor
@Tag(name = "Fleet", description = "Fleet and vehicle management")
public class FleetController {

    private final FleetService fleetService;
    private final FleetLogbookService logbookService;
    private final FleetCostService costService;
    private final OdometerCorrectionService odometerCorrectionService;
    private final za.co.handyflow.platform.fleet.application.internal.ComplianceRegisterPdfService complianceRegisterPdfService;
    private final za.co.handyflow.platform.fleet.application.internal.FleetMonthlyReportPdfService monthlyReportPdfService;
    private final za.co.handyflow.platform.fleet.application.internal.VehicleHistoryPdfService vehicleHistoryPdfService;
    private final FeatureGuard featureGuard;

    // ── Vehicles ──────────────────────────────────────────────────────────────

    @GetMapping("/vehicles")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    public ResponseEntity<ApiResponse<Page<VehicleResponse>>> getVehicles(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String vehicleType,
            @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(
                fleetService.getVehicles(TenantContext.getTenantIdAsObject(), status, vehicleType, pageable)));
    }

    @GetMapping("/vehicles/{id}")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    public ResponseEntity<ApiResponse<VehicleResponse>> getVehicle(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(
                fleetService.getVehicle(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/vehicles")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_VEHICLE_MANAGE')")
    @Operation(summary = "Register a vehicle, including identity (VIN, engine number, mass ratings) and acquisition details")
    public ResponseEntity<ApiResponse<VehicleResponse>> createVehicle(
            @Valid @RequestBody CreateVehicleRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Vehicle registered",
                        fleetService.createVehicle(TenantContext.getTenantIdAsObject(), request)));
    }

    @PutMapping("/vehicles/{id}")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_VEHICLE_MANAGE')")
    @Operation(summary = "Edit a vehicle's details and identity (full replace; status, odometer and driver have their own endpoints)")
    public ResponseEntity<ApiResponse<VehicleResponse>> updateVehicle(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateVehicleRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Vehicle updated",
                fleetService.updateVehicle(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PatchMapping("/vehicles/{id}/engine-hours")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_VEHICLE_MANAGE')")
    @Operation(summary = "Record an engine-hour meter reading (cannot be lower than the current reading)")
    public ResponseEntity<ApiResponse<VehicleResponse>> updateEngineHours(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateEngineHoursRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Engine hours updated",
                fleetService.updateEngineHours(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PatchMapping("/vehicles/{id}/status")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_VEHICLE_MANAGE')")
    @Operation(summary = "Update vehicle status: AVAILABLE, ON_TRIP, MAINTENANCE, BREAKDOWN, RETIRED")
    public ResponseEntity<ApiResponse<VehicleResponse>> updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateVehicleStatusRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Status updated",
                fleetService.updateStatus(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @DeleteMapping("/vehicles/{id}")
    @PreAuthorize("hasAuthority('FLEET_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteVehicle(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        fleetService.deleteVehicle(TenantContext.getTenantIdAsObject(), id, UserContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Vehicle deleted", null));
    }

    @PostMapping("/vehicles/{id}/odometer-correction")
    @PreAuthorize("hasAuthority('FLEET_ADMIN')")
    @Operation(summary = "Correct a wrong odometer reading (typo, cluster replacement). Needs a reason; every correction is kept")
    public ResponseEntity<ApiResponse<OdometerCorrectionResponse>> correctOdometer(
            @PathVariable UUID id, @Valid @RequestBody OdometerCorrectionRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Odometer corrected",
                odometerCorrectionService.correct(TenantContext.getTenantIdAsObject(), id, UserContext.getCurrentUserId(), request)));
    }

    @GetMapping("/vehicles/{id}/odometer-corrections")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "History of manual odometer corrections for a vehicle")
    public ResponseEntity<ApiResponse<java.util.List<OdometerCorrectionResponse>>> odometerCorrections(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(odometerCorrectionService.history(TenantContext.getTenantIdAsObject(), id)));
    }

    @PatchMapping("/vehicles/{id}/driver")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_VEHICLE_MANAGE')")
    @Operation(summary = "Assign or unassign a driver to a vehicle (pass driverId=null to unassign)")
    public ResponseEntity<ApiResponse<VehicleResponse>> assignDriver(
            @PathVariable UUID id, @RequestBody AssignDriverRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Driver assignment updated",
                fleetService.assignDriver(TenantContext.getTenantIdAsObject(), id, request.driverId())));
    }

    // ── Services ──────────────────────────────────────────────────────────────

    @GetMapping("/vehicles/{id}/services")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    public ResponseEntity<ApiResponse<Page<ServiceResponse>>> getServices(
            @PathVariable UUID id,
            @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(
                fleetService.getServiceHistory(TenantContext.getTenantIdAsObject(), id, pageable)));
    }

    @PostMapping("/vehicles/{id}/services")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_WORKSHOP_MANAGE')")
    public ResponseEntity<ApiResponse<ServiceResponse>> recordService(
            @PathVariable UUID id,
            @Valid @RequestBody CreateServiceRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Service recorded",
                        fleetService.recordService(TenantContext.getTenantIdAsObject(), id, request)));
    }

    // ── Trips ─────────────────────────────────────────────────────────────────

    @GetMapping("/trips")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Get all trips across all vehicles (for logbook view)")
    public ResponseEntity<ApiResponse<Page<TripResponse>>> getAllTrips(
            @RequestParam(required = false) String status,
            @PageableDefault(size = 100) Pageable pageable) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(
                fleetService.getAllTrips(TenantContext.getTenantIdAsObject(), status, pageable)));
    }

    @GetMapping("/vehicles/{id}/trips")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    public ResponseEntity<ApiResponse<Page<TripResponse>>> getVehicleTrips(
            @PathVariable UUID id,
            @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(
                fleetService.getTrips(TenantContext.getTenantIdAsObject(), id, pageable)));
    }

    @PostMapping("/vehicles/{id}/trips/start")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_TRIP_RECORD')")
    @Operation(summary = "Start a trip on a vehicle — sets status to ON_TRIP")
    public ResponseEntity<ApiResponse<TripResponse>> startTrip(
            @PathVariable UUID id,
            @Valid @RequestBody StartTripRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Trip started",
                        fleetService.startTrip(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @PostMapping("/vehicles/{id}/trips/end")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_TRIP_RECORD')")
    @Operation(summary = "End the active trip on a vehicle — returns to AVAILABLE")
    public ResponseEntity<ApiResponse<TripResponse>> endTrip(
            @PathVariable UUID id,
            @Valid @RequestBody EndTripRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success("Trip ended",
                fleetService.endTrip(TenantContext.getTenantIdAsObject(), id, request)));
    }

    @GetMapping(value = "/compliance-register.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "The fleet compliance register PDF: every vehicle's licence disc, roadworthy, insurance, tracking, service and inspection status")
    public ResponseEntity<byte[]> downloadComplianceRegister() {
        featureGuard.requireModule("fleet");
        byte[] pdf = complianceRegisterPdfService.generate(TenantContext.getTenantIdAsObject());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"compliance-register.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping(value = "/vehicles/{id}/history.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "The vehicle history report PDF: identity, ownership, services, accidents, odometer corrections, lifecycle, lifetime cost")
    public ResponseEntity<byte[]> downloadVehicleHistory(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        byte[] pdf = vehicleHistoryPdfService.generate(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"vehicle-history.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping(value = "/monthly-report.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "The monthly fleet report PDF: cost by type against last month, cost per vehicle, highlights (default: last month)")
    public ResponseEntity<byte[]> downloadMonthlyReport(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") java.time.YearMonth month) {
        featureGuard.requireModule("fleet");
        byte[] pdf = monthlyReportPdfService.generate(TenantContext.getTenantIdAsObject(), month);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"fleet-report-" + (month == null ? "last-month" : month) + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    // ── SARS Logbook Export ──────────────────────────────────────────────────

    @GetMapping(value = "/vehicles/{id}/logbook.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Download a SARS travel logbook PDF for a vehicle (defaults to current SA tax year; driverId limits it to one driver)")
    public ResponseEntity<byte[]> downloadLogbookPdf(
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID driverId) {
        featureGuard.requireModule("fleet");
        byte[] pdf = logbookService.generatePdf(TenantContext.getTenantIdAsObject(), id, from, to, driverId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"logbook.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    // FIX: this endpoint was entirely missing from the original 1.7 fix —
    // confirmed present in the real codebase (logbookService.generateExcel())
    // while tracking down the PDF method-name compile error above. Same
    // gap: was on generic USER_READ, corrected to FLEET_READ here.
    @GetMapping(value = "/vehicles/{id}/logbook.xlsx",
            produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Download a SARS travel logbook Excel workbook for a vehicle (defaults to current SA tax year)")
    public ResponseEntity<byte[]> downloadLogbookExcel(
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID driverId) {
        featureGuard.requireModule("fleet");
        byte[] excel = logbookService.generateExcel(TenantContext.getTenantIdAsObject(), id, from, to, driverId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"logbook.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(excel);
    }

    // ── Cost ──────────────────────────────────────────────────────────────────

    @GetMapping("/vehicles/{id}/cost-summary")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Cost-per-km breakdown for one vehicle (service + fuel cost over total km driven)")
    public ResponseEntity<ApiResponse<VehicleCostSummaryResponse>> getVehicleCostSummary(@PathVariable UUID id) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(
                costService.getCostSummary(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/cost-summary")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Cost-per-km breakdown for every vehicle in the fleet, sorted most expensive first")
    public ResponseEntity<ApiResponse<List<VehicleCostSummaryResponse>>> getFleetCostSummary() {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(
                costService.getFleetCostSummary(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/cost-report")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Running cost of the fleet for a period, split by cost type and by vehicle (default: this month so far)")
    public ResponseEntity<ApiResponse<FleetCostReport>> getCostReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        featureGuard.requireModule("fleet");
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg"));
        return ResponseEntity.ok(ApiResponse.success(costService.report(
                TenantContext.getTenantIdAsObject(),
                from != null ? from : today.withDayOfMonth(1),
                to != null ? to : today)));
    }

    // ── Fuel fill-ups ─────────────────────────────────────────────────────────

    @GetMapping("/vehicles/{id}/fuel")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Get fuel fill-up log for a vehicle")
    public ResponseEntity<ApiResponse<Page<FuelFillupResponse>>> getFuelLog(
            @PathVariable UUID id,
            @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(
                fleetService.getFuelLog(TenantContext.getTenantIdAsObject(), id, pageable)));
    }

    @PostMapping("/vehicles/{id}/fuel")
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_FUEL_RECORD')")
    @Operation(summary = "Log a fuel fill-up (separate from trips)")
    public ResponseEntity<ApiResponse<FuelFillupResponse>> logFuel(
            @PathVariable UUID id,
            @Valid @RequestBody LogFuelRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Fuel logged",
                        fleetService.logFuel(TenantContext.getTenantIdAsObject(), id, request)));
    }
}