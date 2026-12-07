package za.co.handyflow.platform.fuel.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fuel.application.internal.FuelListSummaryService;
import za.co.handyflow.platform.fuel.application.internal.FuelScopeService;
import za.co.handyflow.platform.fuel.dto.ListSummaryDtos.DispatchSummary;
import za.co.handyflow.platform.fuel.dto.ListSummaryDtos.ReceiptSummary;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;

/** Totals over every record, for the tiles above the lists (which show only the latest page). Same depot limits as the lists. */
@RestController
@RequestMapping("/api/v1/fuel")
@RequiredArgsConstructor
@Tag(name = "Fuel List Summaries", description = "Server-side totals for the dispatch and receipt lists")
public class FuelListSummaryController {

    private final FuelListSummaryService service;
    private final FuelScopeService scopeService;
    private final FeatureGuard featureGuard;

    /** {@code month} is yyyy-MM in South African time; the current month when omitted. */
    @GetMapping("/dispatches/summary")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<DispatchSummary>> dispatches(@RequestParam(required = false) String month) {
        featureGuard.requireModule("fuel");
        YearMonth m;
        try {
            m = month == null || month.isBlank() ? YearMonth.now(ZoneId.of("Africa/Johannesburg")) : YearMonth.parse(month.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Month must look like 2026-12.");
        }
        return ResponseEntity.ok(ApiResponse.success(service.dispatches(TenantContext.getTenantIdAsObject(), m, allowedTanks())));
    }

    @GetMapping("/receipts/summary")
    @PreAuthorize("hasAuthority('FUEL_READ')")
    public ResponseEntity<ApiResponse<ReceiptSummary>> receipts(@RequestParam(required = false) UUID tankId, @RequestParam(required = false) String month) {
        featureGuard.requireModule("fuel");
        YearMonth m = null; // no month means all time
        if (month != null && !month.isBlank()) {
            try { m = YearMonth.parse(month.trim()); }
            catch (DateTimeParseException e) { throw new IllegalArgumentException("Month must look like 2026-12."); }
        }
        return ResponseEntity.ok(ApiResponse.success(service.receipts(TenantContext.getTenantIdAsObject(), tankId, m, allowedTanks())));
    }

    private Set<UUID> allowedTanks() {
        return scopeService.allowedTankIds(TenantContext.getTenantIdAsObject(), FuelScopeService.currentUserOrNull());
    }
}
