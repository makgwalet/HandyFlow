package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokAdviserStatementService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Map;
import java.util.UUID;

/**
 * An adviser's share of a month's recorded income, by policy. Admins and see-all holders may open anyone's; everyone else only their own (the service checks
 * and then names no client). Read-only, never cached.
 */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
@Tag(name = "Insurance Brokerage - Adviser statement")
public class InsBrokAdviserStatementController {

    private final InsBrokAdviserStatementService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/adviser-statement")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN','INSURANCEBROKERAGE_VIEW_ALL')")
    @Operation(summary = "One adviser's share of the income recorded in a month (month as 2026-12; the adviser defaults to you)")
    public ResponseEntity<ApiResponse<Map<String, Object>>> statement(@RequestParam String month, @RequestParam(required = false) UUID adviserUserId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(ApiResponse.success(service.statement(TenantContext.getTenantIdAsObject(), month, adviserUserId)));
    }
}
