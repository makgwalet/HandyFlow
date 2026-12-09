package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkComplianceService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - compliance calendar", description = "Deadlines the practice tracks for each client")
public class BkComplianceController {

    private final BkComplianceService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/compliance/calendar")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<List<BkComplianceService.Entry>>> calendar(@RequestParam(defaultValue = "60") int days) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.calendar(TenantContext.getTenantIdAsObject(), days, LocalDate.now())));
    }

    @GetMapping("/clients/{clientId}/compliance")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<List<BkComplianceService.Item>>> items(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.items(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/compliance")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<List<BkComplianceService.Item>>> add(@PathVariable UUID clientId, @RequestBody BkComplianceService.ItemRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Deadline added", service.addItem(TenantContext.getTenantIdAsObject(), clientId, request, TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/clients/{clientId}/compliance/{itemId}")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<List<BkComplianceService.Item>>> remove(@PathVariable UUID clientId, @PathVariable UUID itemId) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Deadline removed", service.remove(TenantContext.getTenantIdAsObject(), clientId, itemId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/clients/{clientId}/compliance/{itemId}/done")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> done(@PathVariable UUID clientId, @PathVariable UUID itemId, @RequestBody BkComplianceService.DoneRequest request) {
        featureGuard.requireModule("bookkeeping");
        service.markDone(TenantContext.getTenantIdAsObject(), clientId, itemId, request, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Marked done", null));
    }
}
