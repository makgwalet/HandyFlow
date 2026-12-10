package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.TransparencyService;
import za.co.handyflow.platform.auditpractice.application.internal.TransparencyService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The firm's own transparency report. */
@RestController("auditPracticeTransparencyController")
@RequestMapping("/api/v1/audit-practice/transparency")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Transparency report")
public class TransparencyController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final TransparencyService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Report>>> list() { return ok(service.list(tenant())); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Report>>> create(@RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Report drafted", service.create(tenant(), b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Report>>> edit(@PathVariable UUID id, @RequestBody Body b) { return ok(service.edit(tenant(), id, b)); }

    @DeleteMapping("/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Report>>> remove(@PathVariable UUID id) { return ok(service.remove(tenant(), id)); }

    @PostMapping("/{id}/approve") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Report>>> approve(@PathVariable UUID id) { return ok(service.approve(tenant(), id, TenantContext.getCurrentUserId())); }

    @PostMapping("/{id}/withdraw") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Report>>> withdraw(@PathVariable UUID id, @RequestBody ReasonBody b) { return ok(service.withdraw(tenant(), id, b.reason())); }

    @PostMapping("/{id}/publish") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Report>>> publish(@PathVariable UUID id, @RequestBody PublishBody b) { return ok(service.publish(tenant(), id, b.publishedOn(), TenantContext.getCurrentUserId())); }
}
