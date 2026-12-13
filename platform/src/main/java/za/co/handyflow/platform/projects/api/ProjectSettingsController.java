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
