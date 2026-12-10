package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.StatementRules;
import za.co.handyflow.platform.auditpractice.application.internal.StatementService;
import za.co.handyflow.platform.auditpractice.application.internal.StatementService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The statement layout of an engagement and the draft financial statements. */
@RestController("auditPracticeStatementController")
@RequestMapping("/api/v1/audit-practice/engagements/{id}")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Draft statements")
public class StatementController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final StatementService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/statement-lines") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Line>>> lines(@PathVariable UUID id) { return ok(service.lines(tenant(), id)); }

    @PostMapping("/statement-lines") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Line>>> add(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Statement line added", service.add(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/statement-lines/{lid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Line>>> edit(@PathVariable UUID id, @PathVariable UUID lid, @RequestBody Body b) { return ok(service.edit(tenant(), id, lid, b)); }

    @DeleteMapping("/statement-lines/{lid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Line>>> remove(@PathVariable UUID id, @PathVariable UUID lid) { return ok(service.remove(tenant(), id, lid)); }

    @GetMapping("/statements") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<StatementRules.Draft>> draft(@PathVariable UUID id) { return ok(service.draft(tenant(), id)); }
}
