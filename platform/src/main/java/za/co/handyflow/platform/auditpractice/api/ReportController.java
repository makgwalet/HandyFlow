package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.ReportService;
import za.co.handyflow.platform.auditpractice.application.internal.ReportService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The firm's report on an engagement. */
@RestController("auditPracticeReportController")
@RequestMapping("/api/v1/audit-practice/engagements/{id}/reports")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Report")
public class ReportController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final ReportService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static UUID me() { return TenantContext.getCurrentUserId(); }
    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> create(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Report drafted", service.create(tenant(), id, b.body(), me())));
    }

    @PutMapping("/{rid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> edit(@PathVariable UUID id, @PathVariable UUID rid, @RequestBody Body b) { return ok(service.edit(tenant(), id, rid, b.body())); }

    @DeleteMapping("/{rid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> remove(@PathVariable UUID id, @PathVariable UUID rid) { return ok(service.remove(tenant(), id, rid)); }

    @PostMapping("/{rid}/approve") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> approve(@PathVariable UUID id, @PathVariable UUID rid, @RequestBody ApproveBody b) { return ok(service.approve(tenant(), id, rid, b.reportDate(), me())); }

    @PostMapping("/{rid}/withdraw") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> withdraw(@PathVariable UUID id, @PathVariable UUID rid, @RequestBody ReasonBody b) { return ok(service.withdraw(tenant(), id, rid, b.reason())); }

    @PostMapping("/{rid}/issue") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> issue(@PathVariable UUID id, @PathVariable UUID rid, @RequestBody IssueBody b) { return ok(service.issue(tenant(), id, rid, b.issuedOn(), me())); }
}
