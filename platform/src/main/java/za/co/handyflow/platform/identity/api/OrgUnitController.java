package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.identity.org.OrgUnits;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Branches, departments, teams and sites of the company, to limit roles to. */
@RestController
@RequestMapping("/api/v1/org-units")
@RequiredArgsConstructor
@Tag(name = "Branches and sites", description = "One tree for the whole company")
public class OrgUnitController {

    private final OrgUnits units;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_READ', 'USER_UPDATE', 'SETTINGS_MANAGE')")
    @Operation(summary = "All units with what they stand for in the applications")
    public ResponseEntity<ApiResponse<List<OrgUnits.Unit>>> list() { return ResponseEntity.ok(ApiResponse.success(units.list(TenantContext.getTenantIdAsObject()))); }

    @PostMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Add a unit")
    public ResponseEntity<ApiResponse<OrgUnits.Unit>> create(@RequestBody OrgUnits.Save body) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(units.create(TenantContext.getTenantIdAsObject(), body))); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Rename, move or close a unit")
    public ResponseEntity<ApiResponse<OrgUnits.Unit>> update(@PathVariable UUID id, @RequestBody OrgUnits.Save body) { return ResponseEntity.ok(ApiResponse.success(units.update(TenantContext.getTenantIdAsObject(), id, body))); }
}
