package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.BranchService;
import za.co.handyflow.platform.accountant.application.internal.BranchService.BranchRow;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.UUID;

/** Branches (offices). They organise clients; they do not limit who can see a client. */
@RestController
@RequestMapping("/api/v1/accountant")
@RequiredArgsConstructor
@Tag(name = "Accountant - branches")
public class AccountantBranchController {

    private final BranchService branches;

    public record BranchRequest(String name, String code, String city, Boolean active) {}
    public record AssignRequest(UUID branchId) {}

    @GetMapping("/branches")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Branches with their clients (only those you may see), FICA gaps and overdue deadlines")
    public ResponseEntity<ApiResponse<BranchService.Overview>> list() {
        return ResponseEntity.ok(ApiResponse.success("Success", branches.overview(TenantContext.getTenantIdAsObject(), LocalDate.now())));
    }

    @PostMapping("/branches")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_PRACTICE_MANAGE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Create a branch")
    public ResponseEntity<ApiResponse<BranchRow>> create(@RequestBody BranchRequest r) {
        return ResponseEntity.ok(ApiResponse.success("Branch created", branches.create(TenantContext.getTenantIdAsObject(), r.name(), r.code(), r.city(),
                TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @PutMapping("/branches/{id}")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_PRACTICE_MANAGE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Change a branch's name, code or city, or switch it on or off")
    public ResponseEntity<ApiResponse<BranchRow>> update(@PathVariable UUID id, @RequestBody BranchRequest r) {
        return ResponseEntity.ok(ApiResponse.success("Branch updated", branches.update(TenantContext.getTenantIdAsObject(), id, r.name(), r.code(), r.city(),
                r.active() == null || r.active(), LocalDate.now())));
    }

    @DeleteMapping("/branches/{id}")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_PRACTICE_MANAGE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Delete a branch that has no clients")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        branches.delete(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Branch deleted", null));
    }

    @PutMapping("/clients/{clientId}/branch")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Put a client in a branch, or take it out (branchId null)")
    public ResponseEntity<ApiResponse<Void>> assign(@PathVariable UUID clientId, @RequestBody AssignRequest r) {
        branches.assign(TenantContext.getTenantIdAsObject(), clientId, r == null ? null : r.branchId());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
