package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.ClientGroupService;
import za.co.handyflow.platform.accountant.application.internal.ClientGroupService.GroupRow;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Client groups: related entities kept together. Members shown are limited to the clients the caller may see. */
@RestController
@RequestMapping("/api/v1/accountant")
@RequiredArgsConstructor
@Tag(name = "Accountant - client groups")
public class AccountantGroupController {

    private final ClientGroupService groups;
    private final za.co.handyflow.platform.accountant.application.internal.GroupStatementService statements;

    public record GroupRequest(String name, String notes) {}
    public record AssignRequest(UUID groupId) {}

    @GetMapping("/client-groups")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Client groups with their members, FICA gaps and overdue deadlines")
    public ResponseEntity<ApiResponse<List<GroupRow>>> list() {
        return ResponseEntity.ok(ApiResponse.success("Success", groups.list(TenantContext.getTenantIdAsObject(), LocalDate.now())));
    }

    @GetMapping("/client-groups/{id}/statement")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "One statement for the group: unpaid fee notes of every member you can see, with ageing. A view, not a new invoice.")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.accountant.application.internal.GroupStatementService.Statement>> statement(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Success", statements.statement(TenantContext.getTenantIdAsObject(), id, LocalDate.now())));
    }

    @PostMapping("/client-groups")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Create a client group")
    public ResponseEntity<ApiResponse<GroupRow>> create(@RequestBody GroupRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Group created", groups.create(TenantContext.getTenantIdAsObject(),
                req.name(), req.notes(), TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @PutMapping("/client-groups/{id}")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Rename a client group or change its notes")
    public ResponseEntity<ApiResponse<GroupRow>> update(@PathVariable UUID id, @RequestBody GroupRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Group updated", groups.update(TenantContext.getTenantIdAsObject(),
                id, req.name(), req.notes(), LocalDate.now())));
    }

    @DeleteMapping("/client-groups/{id}")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Delete an empty client group")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        groups.delete(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Group deleted", null));
    }

    @PutMapping("/clients/{clientId}/group")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Put a client in a group, or take it out (groupId null)")
    public ResponseEntity<ApiResponse<Void>> assign(@PathVariable UUID clientId, @RequestBody AssignRequest req) {
        groups.assign(TenantContext.getTenantIdAsObject(), clientId, req == null ? null : req.groupId());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
