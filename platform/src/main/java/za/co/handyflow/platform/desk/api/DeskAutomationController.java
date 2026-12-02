package za.co.handyflow.platform.desk.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.desk.application.internal.DeskAutomationService;
import za.co.handyflow.platform.desk.dto.DeskAutomationDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Automation rules are set up by Desk administrators; managers can see what ran. */
@RestController
@RequestMapping("/api/v1/desk/automation")
@RequiredArgsConstructor
@Tag(name = "Desk automation")
public class DeskAutomationController {

    private final DeskAutomationService automation;

    @GetMapping("/rules")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    public ResponseEntity<ApiResponse<List<RuleView>>> rules() {
        return ResponseEntity.ok(ApiResponse.success(automation.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/rules")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    public ResponseEntity<ApiResponse<RuleView>> create(@RequestBody RuleRequest req) {
        return ResponseEntity.ok(ApiResponse.success(automation.create(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), req)));
    }

    @PutMapping("/rules/{id}")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    public ResponseEntity<ApiResponse<RuleView>> update(@PathVariable UUID id, @RequestBody RuleRequest req) {
        return ResponseEntity.ok(ApiResponse.success(automation.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @DeleteMapping("/rules/{id}")
    @PreAuthorize("hasAuthority('DESK_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        automation.delete(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/runs")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    public ResponseEntity<ApiResponse<List<RunView>>> runs(@RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(ApiResponse.success(automation.runs(TenantContext.getTenantIdAsObject(), limit)));
    }
}
