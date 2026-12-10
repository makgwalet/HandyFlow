package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.AccountMapService;
import za.co.handyflow.platform.auditpractice.application.internal.AccountMapService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The account map of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/accounts")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Account map")
public class AccountMapController {

    public record ImportBody(String text) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final AccountMapService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> add(@PathVariable UUID id, @RequestBody AccountBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Account added", service.add(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/import") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ImportResult>> importLines(@PathVariable UUID id, @RequestBody ImportBody b) { return ok(service.importLines(tenant(), id, b.text(), TenantContext.getCurrentUserId())); }

    @PutMapping("/{accountId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> change(@PathVariable UUID id, @PathVariable UUID accountId, @RequestBody AccountBody b) { return ok(service.change(tenant(), id, accountId, b)); }

    @DeleteMapping("/{accountId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> remove(@PathVariable UUID id, @PathVariable UUID accountId) { return ok(service.remove(tenant(), id, accountId)); }
}
