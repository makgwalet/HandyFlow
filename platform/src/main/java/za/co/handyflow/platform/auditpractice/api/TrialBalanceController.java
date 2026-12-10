package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.TrialBalanceService;
import za.co.handyflow.platform.auditpractice.application.internal.TrialBalanceService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Trial balance snapshots and the lead schedule of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Trial balance")
public class TrialBalanceController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final TrialBalanceService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/trial-balances") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Row>>> list(@PathVariable UUID id) { return ok(service.list(tenant(), id)); }

    @GetMapping("/trial-balances/{tid}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Detail>> detail(@PathVariable UUID id, @PathVariable UUID tid) { return ok(service.detail(tenant(), id, tid)); }

    @PostMapping("/trial-balances") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> importTb(@PathVariable UUID id, @RequestBody ImportBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Trial balance saved", service.importTb(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/lead-schedule") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<LeadSchedule>> lead(@PathVariable UUID id) { return ok(service.lead(tenant(), id)); }
}
