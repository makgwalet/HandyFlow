package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkPeriodService;
import za.co.handyflow.platform.bookkeeping.dto.BkPeriodDtos;
import za.co.handyflow.platform.bookkeeping.dto.BkPeriodResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - Periods", description = "A client's monthly bookkeeping periods — OPEN periods accept new journal entries, CLOSED ones don't")
public class BkPeriodController {

    private final BkPeriodService periodService;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/periods")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<Page<BkPeriodResponse>>> getPeriods(
            @PathVariable UUID clientId, @PageableDefault(size = 20) Pageable pageable) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(
                periodService.getPeriods(TenantContext.getTenantIdAsObject(), clientId, pageable)));
    }

    @GetMapping("/periods/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkPeriodResponse>> getPeriod(@PathVariable UUID id) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(periodService.getPeriod(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/periods/{id}/close-check")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkPeriodDtos.CloseCheck>> closeCheck(@PathVariable UUID id) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(periodService.closeCheck(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/clients/{clientId}/period-events")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @io.swagger.v3.oas.annotations.Operation(summary = "Every close and reopen across a client's months, newest first, up to 200")
    public ResponseEntity<ApiResponse<List<BkPeriodDtos.ClientEvent>>> clientEvents(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(periodService.clientEvents(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @GetMapping("/periods/{id}/events")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<List<BkPeriodDtos.Event>>> events(@PathVariable UUID id) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(periodService.events(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/periods/{id}/close")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_PERIOD_CLOSE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkPeriodResponse>> close(@PathVariable UUID id,
            @RequestBody(required = false) BkPeriodDtos.CloseRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Period closed",
                periodService.close(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), request)));
    }

    @PostMapping("/periods/{id}/reopen")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_PERIOD_REOPEN','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkPeriodResponse>> reopen(@PathVariable UUID id,
            @RequestBody(required = false) BkPeriodDtos.ReopenRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Period reopened",
                periodService.reopen(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), request)));
    }
}
