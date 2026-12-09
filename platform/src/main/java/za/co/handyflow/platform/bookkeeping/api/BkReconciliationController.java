package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkReconciliationService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping/clients/{clientId}/bank-accounts/{bankAccountId}/reconciliations")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - reconciliations", description = "A bank reconciliation as a signed record")
public class BkReconciliationController {

    private final BkReconciliationService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<List<BkReconciliationService.Record>>> list(@PathVariable UUID clientId, @PathVariable UUID bankAccountId) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), clientId, bankAccountId)));
    }

    @GetMapping("/figures")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkReconciliationService.Figures>> figures(@PathVariable UUID clientId, @PathVariable UUID bankAccountId,
            @RequestParam int year, @RequestParam int month, @RequestParam(required = false) BigDecimal opening, @RequestParam(required = false) BigDecimal closing) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.figures(TenantContext.getTenantIdAsObject(), clientId, bankAccountId, year, month, opening, closing)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkReconciliationService.Record>> signOff(@PathVariable UUID clientId, @PathVariable UUID bankAccountId,
            @RequestBody BkReconciliationService.SignRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Reconciliation signed off", service.signOff(TenantContext.getTenantIdAsObject(), clientId,
                bankAccountId, TenantContext.getCurrentUserId(), request)));
    }

    @PostMapping("/{reconciliationId}/review")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkReconciliationService.Record>> review(@PathVariable UUID clientId, @PathVariable UUID bankAccountId,
            @PathVariable UUID reconciliationId, @RequestBody(required = false) BkReconciliationService.ReviewRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Reconciliation reviewed", service.review(TenantContext.getTenantIdAsObject(), clientId,
                bankAccountId, reconciliationId, TenantContext.getCurrentUserId(), request)));
    }
}
