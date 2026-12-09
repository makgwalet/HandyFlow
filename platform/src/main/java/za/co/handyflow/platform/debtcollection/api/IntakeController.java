package za.co.handyflow.platform.debtcollection.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.debtcollection.application.internal.IntakeService;
import za.co.handyflow.platform.debtcollection.application.internal.IntakeService.Overview;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/debtcollection/intake")
@RequiredArgsConstructor
@Tag(name = "Debt Collection - Intake")
public class IntakeController {

    private final IntakeService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/overdue")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Customers with overdue invoices and no open case, largest first. Read-only: opens nothing")
    public ResponseEntity<ApiResponse<Overview>> overdue(@RequestParam(defaultValue = "30") int minDaysOverdue,
                                                         @RequestParam(required = false) BigDecimal minBalance) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.overview(TenantContext.getTenantIdAsObject(), minDaysOverdue, minBalance)));
    }
}
