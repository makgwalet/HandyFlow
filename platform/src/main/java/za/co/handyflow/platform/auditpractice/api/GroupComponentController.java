package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.GroupComponentService;
import za.co.handyflow.platform.auditpractice.application.internal.GroupComponentService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The components of a group engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/components")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Group components")
public class GroupComponentController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final GroupComponentService service;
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
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Component added", service.create(tenant(), id, b, me())));
    }

    @PutMapping("/{cid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> edit(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody Body b) { return ok(service.edit(tenant(), id, cid, b, me())); }

    @PostMapping("/{cid}/instruct") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> instruct(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody InstructBody b) { return ok(service.instruct(tenant(), id, cid, b, me())); }

    @PostMapping("/{cid}/response") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> respond(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody GroupComponentService.ResponseBody b) { return ok(service.respond(tenant(), id, cid, b, me())); }

    @PostMapping("/{cid}/withdraw") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> withdraw(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody ReasonBody b) { return ok(service.withdraw(tenant(), id, cid, b.reason(), me())); }
}
