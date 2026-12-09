package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkYearEndService;
import za.co.handyflow.platform.bookkeeping.dto.BkJournalEntryResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping/clients/{clientId}/year-end")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - financial year end", description = "A client's year end month, a checklist, and a draft closing journal")
public class BkYearEndController {
    public record MonthRequest(int month) {}
    public record YearRequest(Integer endYear) {}

    private final BkYearEndService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "The year end checklist and figures for the year ending in the client's year end month (defaults to the latest year to have ended)")
    public ResponseEntity<ApiResponse<BkYearEndService.View>> view(@PathVariable UUID clientId, @RequestParam(required = false) Integer endYear) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject(), clientId, endYear)));
    }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> setMonth(@PathVariable UUID clientId, @RequestBody MonthRequest body) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Year end saved", Map.of("month",
                service.setYearEnd(TenantContext.getTenantIdAsObject(), clientId, body.month(), TenantContext.getCurrentUserId()))));
    }

    @PostMapping("/closing-journal")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Draft the closing journal that moves the year's revenue and expenses to retained earnings. It is a draft; it still has to be posted.")
    public ResponseEntity<ApiResponse<BkJournalEntryResponse>> draft(@PathVariable UUID clientId, @RequestBody(required = false) YearRequest body) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Closing journal drafted", service.draftClosing(TenantContext.getTenantIdAsObject(), clientId,
                body == null ? null : body.endYear(), TenantContext.getCurrentUserId())));
    }
}
