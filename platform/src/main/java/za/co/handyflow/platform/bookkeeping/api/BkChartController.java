package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartRules.Result;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartService;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartService.Applied;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartService.Request;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartService.TemplateInfo;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping/clients/{clientId}/chart")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - chart templates and import", description = "Add accounts to a client's chart from a starter template or an imported list. Add-only.")
public class BkChartController {
    private final BkChartService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/templates")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<List<TemplateInfo>>> templates(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.templates()));
    }

    @PostMapping("/preview")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "What a template or imported list would add, what is already there and what is wrong, without saving")
    public ResponseEntity<ApiResponse<Result>> preview(@PathVariable UUID clientId, @RequestBody Request body) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.preview(TenantContext.getTenantIdAsObject(), clientId, body)));
    }

    @PostMapping("/apply")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Add the accounts. Existing accounts are never changed.")
    public ResponseEntity<ApiResponse<Applied>> apply(@PathVariable UUID clientId, @RequestBody Request body) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Accounts added", service.apply(TenantContext.getTenantIdAsObject(), clientId, body)));
    }
}
