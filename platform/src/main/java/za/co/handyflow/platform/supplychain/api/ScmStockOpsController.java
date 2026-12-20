package za.co.handyflow.platform.supplychain.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.supplychain.application.internal.ScStockOpsService;
import za.co.handyflow.platform.supplychain.application.internal.ScStockOpsService.Request;
import za.co.handyflow.platform.supplychain.application.internal.ScStockOpsService.Result;

/** SC-6: transfers between locations and manual adjustments (up, down, write-off), each with a reason. */
@RestController
@RequestMapping("/api/v1/supply-chain/stock")
@RequiredArgsConstructor
@Tag(name = "Supply Chain stock operations")
public class ScmStockOpsController {

    private final FeatureGuard featureGuard;
    private final ScStockOpsService service;

    @ModelAttribute
    void requireSupplyChainModule() { featureGuard.requireModule("supply_chain"); }

    @PostMapping("/transfers")
    @PreAuthorize("hasAnyAuthority('SCM_STOCK_ADJUST','SCM_ADMIN')")
    @Operation(summary = "Move stock from one location to another (needs a reason; never below zero)")
    public ResponseEntity<ApiResponse<Result>> transfer(@RequestBody Request req) {
        return ResponseEntity.ok(ApiResponse.success("Stock transferred", service.transfer(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), req)));
    }

    @PostMapping("/adjustments")
    @PreAuthorize("hasAnyAuthority('SCM_STOCK_ADJUST','SCM_ADMIN')")
    @Operation(summary = "Adjust stock at one location: kind UP, DOWN or WASTE, with a reason; never below zero")
    public ResponseEntity<ApiResponse<Result>> adjust(@RequestBody Request req) {
        return ResponseEntity.ok(ApiResponse.success("Stock adjusted", service.adjust(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), req)));
    }
}
