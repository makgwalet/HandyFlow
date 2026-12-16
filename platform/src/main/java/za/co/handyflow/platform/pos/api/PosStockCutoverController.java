package za.co.handyflow.platform.pos.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.pos.application.internal.PosStockCutoverService;
import za.co.handyflow.platform.pos.dto.StockCopyResult;
import za.co.handyflow.platform.pos.dto.StockCutoverReport;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** Moving a business's POS stock into Supply Chain. Every route needs POS_ADMIN and none runs by itself. */
@RestController
@RequestMapping("/api/v1/pos/stock-cutover")
@RequiredArgsConstructor
@Tag(name = "POS & Stock", description = "Point of sale, inventory management and purchase orders")
public class PosStockCutoverController {

    private final PosStockCutoverService service;

    @GetMapping("/report")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Read-only report: what must be cleared before POS stock can move to Supply Chain, with POS and Supply Chain quantities side by side")
    public ResponseEntity<ApiResponse<StockCutoverReport>> report() {
        return ResponseEntity.ok(ApiResponse.success(service.report(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/copy-balances")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Write each POS balance into Supply Chain as an opening balance. Safe to repeat; never adds to stock already there")
    public ResponseEntity<ApiResponse<StockCopyResult>> copyBalances() {
        return ResponseEntity.ok(ApiResponse.success("Balances copied",
                service.copyBalances(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/switch")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Start selling from Supply Chain stock. Refused unless the report has no blocking finding. Do it while the shop is closed")
    public ResponseEntity<ApiResponse<StockCutoverReport>> switchToSupplyChain() {
        return ResponseEntity.ok(ApiResponse.success("Now using Supply Chain stock",
                service.switchToSupplyChain(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/revert")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Go back to POS's own stock. Refused once any sale, refund or void has moved Supply Chain stock")
    public ResponseEntity<ApiResponse<StockCutoverReport>> revert() {
        return ResponseEntity.ok(ApiResponse.success("Back on POS stock",
                service.revertToPos(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId())));
    }
}
