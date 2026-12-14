package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.projects.application.internal.ProjectRestrictionLookup;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** The one company-wide Projects choice: may everyone with Projects access see every project, or only the people on it? */
@RestController
@RequestMapping("/api/v1/pm/settings")
@RequiredArgsConstructor
@Tag(name = "Projects settings")
public class ProjectSettingsController {

    public record RestrictionRequest(boolean restrictToMembers) {}
    public record RestrictionResponse(boolean restrictToMembers) {}

    private final ProjectRestrictionLookup restriction;
    private final za.co.handyflow.platform.projects.application.internal.ProjectTenantSettings rules;

    public record RulesBody(boolean requireApprovalGate, boolean allowSelfApprovalProjects, boolean allowSelfApprovalChanges,
                            boolean allowSelfApprovalDocuments, String workingDays,
                            java.math.BigDecimal defaultMarkupPct) {}

    @GetMapping("/rules")
    @PreAuthorize("hasAuthority('PM_READ')")
    @Operation(summary = "This company's project rules: approval gate, who may approve their own work, working days")
    public ResponseEntity<ApiResponse<RulesBody>> getRules() {
        return ResponseEntity.ok(ApiResponse.success("Success", toBody(rules.forTenant(tenant()))));
    }

    @PutMapping("/rules")
    @PreAuthorize("hasAuthority('PM_ADMIN')")
    @Operation(summary = "Change this company's project rules (working days apply to new schedule calculations)")
    public ResponseEntity<ApiResponse<RulesBody>> setRules(@RequestBody RulesBody b) {
        try {
            var saved = rules.save(tenant(), new za.co.handyflow.platform.projects.application.internal.ProjectRuleSettingsRules.Values(
                    b.requireApprovalGate(), b.allowSelfApprovalProjects(), b.allowSelfApprovalChanges(),
                    b.allowSelfApprovalDocuments(), b.workingDays(), b.defaultMarkupPct()));
            return ResponseEntity.ok(ApiResponse.success("Saved", toBody(saved)));
        } catch (IllegalArgumentException e) {
            throw new za.co.handyflow.platform.shared.HandyFlowException(e.getMessage(),
                    org.springframework.http.HttpStatus.BAD_REQUEST, "RULES_INVALID");
        }
    }

    private static RulesBody toBody(za.co.handyflow.platform.projects.application.internal.ProjectRuleSettingsRules.Values v) {
        return new RulesBody(v.requireApprovalGate(), v.allowSelfApprovalProjects(), v.allowSelfApprovalChanges(),
                v.allowSelfApprovalDocuments(), v.workingDays(), v.defaultMarkupPct());
    }

    @GetMapping("/restriction")
    @PreAuthorize("hasAuthority('PM_READ')")
    @Operation(summary = "Are projects limited to their members in this company?")
    public ResponseEntity<ApiResponse<RestrictionResponse>> get() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                new RestrictionResponse(restriction.restricted(tenant()))));
    }

    @PutMapping("/restriction")
    @PreAuthorize("hasAuthority('PM_ADMIN')")
    @Operation(summary = "Limit projects to their members, or let everyone with Projects access see them all")
    public ResponseEntity<ApiResponse<RestrictionResponse>> set(@RequestBody RestrictionRequest req) {
        restriction.set(tenant(), req.restrictToMembers());
        return ResponseEntity.ok(ApiResponse.success("Saved", new RestrictionResponse(req.restrictToMembers())));
    }

    private static UUID tenant() { return TenantContext.getTenantIdAsObject().getValue(); }
}
