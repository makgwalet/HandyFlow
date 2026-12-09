package za.co.handyflow.platform.debtcollection.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.debtcollection.application.internal.CaseTeamService;
import za.co.handyflow.platform.debtcollection.application.internal.CaseTeamService.Team;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Teams that limit which collection cases people see (only when a role lacks DEBTCOLLECTION_ALL_TEAMS). */
@RestController
@RequestMapping("/api/v1/debtcollection")
@RequiredArgsConstructor
@Tag(name = "Debt Collection - Teams")
public class CaseTeamController {

    public record NameBody(String name, Boolean active) {}
    public record MembersBody(List<UUID> userIds) {}
    public record CaseTeamBody(UUID teamId) {}

    private final CaseTeamService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/teams")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_READ','DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<List<Team>>> list() {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/teams")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<Team>> create(@RequestBody NameBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Team created",
                service.create(TenantContext.getTenantIdAsObject(), b.name(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/teams/{id}")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<Team>> update(@PathVariable UUID id, @RequestBody NameBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.update(TenantContext.getTenantIdAsObject(), id, b.name(),
                b.active() == null || b.active())));
    }

    @PutMapping("/teams/{id}/members")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Replace the people on a team")
    public ResponseEntity<ApiResponse<Team>> members(@PathVariable UUID id, @RequestBody MembersBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.setMembers(TenantContext.getTenantIdAsObject(), id, b.userIds())));
    }

    @PutMapping("/cases/{caseId}/team")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Put a case on a team, or take it off every team (teamId null)")
    public ResponseEntity<ApiResponse<Void>> assign(@PathVariable UUID caseId, @RequestBody CaseTeamBody b) {
        featureGuard.requireModule("debtcollection");
        service.assignCase(TenantContext.getTenantIdAsObject(), caseId, b.teamId());
        return ResponseEntity.ok(ApiResponse.success("Case team set", null));
    }
}
