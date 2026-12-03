package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.ClientLifecycleService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** A client's stage in the engagement and the history of moves. */
@RestController
@RequestMapping("/api/v1/accountant/clients/{clientId}/lifecycle")
@RequiredArgsConstructor
@Tag(name = "Accountant - client lifecycle")
public class AccountantLifecycleController {

    private final ClientLifecycleService lifecycle;

    public record MoveRequest(String stage, String reason, boolean override) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(String m, T body) { return ResponseEntity.ok(ApiResponse.success(m, body)); }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "The client's stage, where it can move next, and the history of moves")
    public ResponseEntity<ApiResponse<ClientLifecycleService.View>> view(@PathVariable UUID clientId) {
        return ok("Success", lifecycle.view(TenantContext.getTenantIdAsObject(), clientId));
    }

    @GetMapping("/readiness")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "What would stop a move to each reachable stage (FICA, engagement letter, unbilled work, unpaid fee notes, open deadlines)")
    public ResponseEntity<ApiResponse<List<ClientLifecycleService.Blockers>>> readiness(@PathVariable UUID clientId) {
        return ok("Success", lifecycle.readiness(TenantContext.getTenantIdAsObject(), clientId));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Move the client to another stage. Closing deactivates it; reactivating brings it back. A failed readiness check can be overridden only by a partner, with a reason")
    public ResponseEntity<ApiResponse<ClientLifecycleService.View>> move(@PathVariable UUID clientId, @RequestBody MoveRequest r, Authentication auth) {
        boolean partner = auth != null && auth.getAuthorities().stream().anyMatch(a -> "ACCOUNTANT_SIGNOFF".equals(a.getAuthority()));
        return ok("Saved", lifecycle.move(TenantContext.getTenantIdAsObject(), clientId, r.stage(), r.reason(), r.override(), partner, TenantContext.getCurrentUserId()));
    }
}
