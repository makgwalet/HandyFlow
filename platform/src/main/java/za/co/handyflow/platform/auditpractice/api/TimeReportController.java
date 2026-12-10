package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.TimeReportService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;

/** Hours against budget across the firm's engagements, and hours by person. Staff time is personal, so it needs the manage permission. */
@RestController("auditPracticeTimeReportController")
@RequestMapping("/api/v1/audit-practice/time-report")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Time report")
public class TimeReportController {

    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final TimeReportService service;
    private final FeatureGuard featureGuard;

    @GetMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<TimeReportService.Report>> report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("auditpractice");
        return ResponseEntity.ok(ApiResponse.success(service.report(TenantContext.getTenantIdAsObject(), from, to)));
    }
}
