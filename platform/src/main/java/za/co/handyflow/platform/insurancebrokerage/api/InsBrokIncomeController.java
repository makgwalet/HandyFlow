package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokIncomeService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.Map;

/** The income report. Read-only, and only for admins and people who hold INSURANCEBROKERAGE_VIEW_ALL (the service checks). */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokIncomeController {

    private final InsBrokIncomeService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/income-report")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_ADMIN','INSURANCEBROKERAGE_VIEW_ALL')")
    @Operation(summary = "Adds up the income recorded over a date range")
    public ResponseEntity<ApiResponse<Map<String, Object>>> report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.report(TenantContext.getTenantIdAsObject(), from, to)));
    }
}
