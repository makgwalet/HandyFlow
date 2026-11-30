package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.BranchService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController("invoicingBranchController")
@RequestMapping("/api/v1/invoicing/branches")
@RequiredArgsConstructor
public class BranchController {

    private final BranchService service;

    public record NewBody(String code, String name) {}
    public record EditBody(String name, boolean active) {}
    public record UsersBody(List<UUID> userIds) {}

    @GetMapping
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Branches, each with the people limited to it; a person limited to branches sees only those they may use")
    public ResponseEntity<ApiResponse<List<BranchService.Branch>>> list() {
        var tenant = TenantContext.getTenantIdAsObject();
        var all = service.list(tenant);
        var allowed = service.allowedBranchIds(tenant, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(allowed.isEmpty() ? all : all.stream().filter(b -> allowed.contains(b.id())).toList()));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Add a branch, with its own number series")
    public ResponseEntity<ApiResponse<BranchService.Branch>> create(@RequestBody NewBody b) {
        return ResponseEntity.ok(ApiResponse.success(service.create(TenantContext.getTenantIdAsObject(), b.code(), b.name())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Rename a branch or switch it on or off")
    public ResponseEntity<ApiResponse<Void>> update(@PathVariable UUID id, @RequestBody EditBody b) {
        service.update(TenantContext.getTenantIdAsObject(), id, b.name(), b.active());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PutMapping("/{id}/users")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Limit these people to this branch (a person limited to branches sees only their documents)")
    public ResponseEntity<ApiResponse<Void>> users(@PathVariable UUID id, @RequestBody UsersBody b) {
        service.setUsers(TenantContext.getTenantIdAsObject(), id, b.userIds());
        return ResponseEntity.ok(ApiResponse.success(null));
    }
}
