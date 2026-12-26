package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.identity.access.AccessExplanation;
import za.co.handyflow.platform.identity.access.Memberships;
import za.co.handyflow.platform.identity.access.RoleAssignments;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The roles of one person in this company, why they can do something, and the end of their access. {@code id} is the user ID; a person of another company is "not found". */
@RestController
@RequestMapping("/api/v1/people/{id}")
@RequiredArgsConstructor
@Tag(name = "People and access", description = "Who holds which role, why, until when")
public class PeopleAccessController {

    public record GiveBody(@NotNull(message = "Choose a role") UUID roleId, @NotBlank(message = "Say why") @Size(max = 500) String reason, Instant from, Instant until, BigDecimal approvalLimit, @Size(max = 200) List<UUID> unitIds) {}
    public record ChangeBody(@NotBlank(message = "Say why") @Size(max = 500) String reason, Instant until, BigDecimal approvalLimit, @Size(max = 200) List<UUID> unitIds) {}
    public record ReasonBody(@NotBlank(message = "Say why") @Size(max = 500) String reason) {}
    public record EndBody(@NotBlank(message = "Say why") @Size(max = 500) String reason, Instant at) {}

    private final RoleAssignments assignments;
    private final AccessExplanation explanation;
    private final Memberships memberships;

    @GetMapping("/access")
    @PreAuthorize("hasAuthority('ROLE_READ') or #id.toString() == authentication.name")
    @Operation(summary = "The roles of a person: now, planned and before. Everybody may see their own")
    public ResponseEntity<ApiResponse<List<RoleAssignments.Assignment>>> access(@PathVariable UUID id) { return ok(assignments.of(tenant(), id)); }

    @GetMapping("/access/explain")
    @PreAuthorize("hasAuthority('ROLE_READ') or #id.toString() == authentication.name")
    @Operation(summary = "What a person can do and which role gives it; with ?permission= why they can or cannot do that one thing")
    public ResponseEntity<ApiResponse<AccessExplanation.View>> explain(@PathVariable UUID id, @RequestParam(required = false) String permission) { return ok(explanation.explain(tenant(), id, permission)); }

    @PostMapping("/assignments")
    @PreAuthorize("hasAuthority('USER_UPDATE')")
    @Operation(summary = "Give a role, with a reason, and if wanted a start, an end, an approval limit and the branches or sites it is for")
    public ResponseEntity<ApiResponse<RoleAssignments.Assignment>> give(@PathVariable UUID id, @Valid @RequestBody GiveBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(assignments.give(tenant(), me(), id, new RoleAssignments.Give(b.roleId(), b.reason(), b.from(), b.until(), b.approvalLimit(), b.unitIds()))));
    }

    @PutMapping("/assignments/{assignmentId}")
    @PreAuthorize("hasAuthority('USER_UPDATE')")
    @Operation(summary = "Another end date, approval limit or places; an empty one takes it away")
    public ResponseEntity<ApiResponse<RoleAssignments.Assignment>> change(@PathVariable UUID id, @PathVariable UUID assignmentId, @Valid @RequestBody ChangeBody b) { return ok(assignments.change(tenant(), me(), id, assignmentId, b.until(), b.approvalLimit(), b.unitIds(), b.reason())); }

    @PostMapping("/assignments/{assignmentId}/take-away")
    @PreAuthorize("hasAuthority('USER_UPDATE')")
    @Operation(summary = "Take a role away. It stays in the history")
    public ResponseEntity<ApiResponse<List<RoleAssignments.Assignment>>> take(@PathVariable UUID id, @PathVariable UUID assignmentId, @Valid @RequestBody ReasonBody b) {
        assignments.take(tenant(), me(), id, assignmentId, b.reason());
        return ok(assignments.of(tenant(), id));
    }

    @PostMapping("/end")
    @PreAuthorize("hasAuthority('USER_DEACTIVATE')")
    @Operation(summary = "End the access of somebody who leaves, now or at a moment. All roles are closed; other companies of the person are not touched")
    public ResponseEntity<ApiResponse<Void>> end(@PathVariable UUID id, @Valid @RequestBody EndBody b) { memberships.end(tenant(), me(), id, b.at(), b.reason()); return ok(null); }

    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID me() { return TenantContext.getCurrentUserId(); }
    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(data)); }
}
