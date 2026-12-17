// security/api/ShiftSwapController.java

package za.co.handyflow.platform.security.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.security.application.internal.ShiftSwapService;
import za.co.handyflow.platform.security.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * ShiftSwapController — REST surface for the two-stage shift swap workflow.
 * <p>
 * FIX: permission sweep — this controller had NO @PreAuthorize anywhere,
 * on any of its 7 endpoints, the same serious gap as RotationController
 * and ClientPortalController's management endpoints found in the same
 * pass. Notably, even approveSwap()/rejectSwap() — explicitly described
 * in this class's own doc comments as "Supervisor approves"/"Supervisor
 * rejects" — were reachable by anyone with a valid session regardless
 * of role.
 * <p>
 * Mixed caller types, same shape as CheckpointScanController (guard
 * self-service actions + supervisor actions on one controller):
 * createSwapRequest/acceptSwap/cancelSwap are guard-initiated (a guard
 * requesting, accepting, or cancelling their OWN swap) — gated
 * hasAnyAuthority('SECURITY_GUARD','SECURITY_MANAGE'), same dual-caller
 * tier as CheckpointScanController's own scan endpoint. approveSwap/
 * rejectSwap are genuinely supervisor-only per this class's own
 * documentation — SECURITY_MANAGE alone. Reads get SECURITY_READ.
 * <p>
 * RESOLVED (mobile gap report GAP-08): the open question below about
 * whether guards can reach createSwapRequest/acceptSwap/cancelSwap has
 * been answered — they couldn't, confirmed directly. Fixed in {@link
 * GuardShiftSwapController} under /api/v1/guard/shifts/swaps, mirroring
 * this controller's own create/accept/cancel logic unchanged (identity
 * resolution and authority were already correct here, purely a routing
 * fix). This controller is untouched and still owns approve/reject and
 * the tenant-wide pending-swaps list, all genuinely supervisor-only.
 * getSwapsByGuard() below also had no guard-reachable equivalent — see
 * GuardShiftSwapController's own GET /my-swaps.
 * <p>
 * NOTE, historical — the open question that prompted the fix above:
 * this controller sits under
 * /api/v1/security/shifts/swaps — the standard tenant-JWT surface, not
 * /api/v1/guard/** (GuardJwtFilter). If guards don't carry tenant JWTs
 * (confirmed true for the newer guard-auth architecture this session's
 * own Gate Access work investigated), then createSwapRequest/acceptSwap/
 * cancelSwap may not actually be callable from a guard's own Shield app
 * today regardless of authority tier — same open auth-surface question
 * already flagged for CheckpointScanController, not solved here either.
 *
 * Workflow summary:
 *   POST   /swaps                       → requesting guard creates a swap request
 *   POST   /swaps/{id}/accept           → proposed guard accepts their end
 *   POST   /swaps/{id}/approve          → supervisor approves and re-assigns the shift
 *   POST   /swaps/{id}/reject           → supervisor rejects
 *   DELETE /swaps/{id}                  → requesting guard cancels
 *
 * Guard identity for accept/cancel comes from TenantContext.getCurrentUserId()
 * so it cannot be spoofed from the request body (same fix as bug #13).
 */
@Tag(name = "Security - Shift Swaps")
@RestController
@RequestMapping("/api/v1/security/shifts/swaps")
@RequiredArgsConstructor
public class ShiftSwapController {

    private final ShiftSwapService swapService;


    /** Optional so a controller built by hand still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.security.application.internal.SiteScopeService scope;

    private void site(UUID siteId) {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.check(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), siteId);
    }

    /** Only a user with access to the whole company may use this: the records are not tied to one site. */
    private void wholeCompany() {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.checkUnrestricted(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId());
    }

    private void child(za.co.handyflow.platform.security.application.internal.SiteScopeService.Kind kind, UUID id) {
        za.co.handyflow.platform.security.application.internal.SiteScopeService.checkChild(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), kind, id);
    }

    private java.util.Set<UUID> allowed() {
        return za.co.handyflow.platform.security.application.internal.SiteScopeService.allowedSites(scope, TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "List open swap requests awaiting supervisor action")
    public ResponseEntity<ApiResponse<Page<ShiftSwapResponse>>> getPendingSwaps(Pageable pageable) {
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                swapService.getPendingSwaps(tenantId, pageable, allowed())));
    }

    @GetMapping("/guard/{guardId}")
    @PreAuthorize("hasAuthority('SECURITY_READ')")
    @Operation(summary = "List all swap requests involving a specific guard")
    public ResponseEntity<ApiResponse<Page<ShiftSwapResponse>>> getSwapsByGuard(
            @PathVariable UUID guardId, Pageable pageable) {
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(
                swapService.getSwapsByGuard(tenantId, guardId, pageable, allowed())));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('SECURITY_GUARD','SECURITY_MANAGE')")
    @Operation(summary = "Request a shift swap",
            description = """
               The requesting guard initiates the swap.
               proposedGuardId is optional — omit for an open request (any available guard).
               A shift can only have one open swap request at a time.
               """)
    public ResponseEntity<ApiResponse<ShiftSwapResponse>> createSwapRequest(
            @Valid @RequestBody CreateSwapRequest req) {
        child(za.co.handyflow.platform.security.application.internal.SiteScopeService.Kind.SHIFT, req.originalShiftId());
        TenantId tenantId        = TenantContext.getTenantIdAsObject();
        UUID     requestingGuard = TenantContext.getCurrentUserId();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(
                        swapService.createSwapRequest(tenantId, requestingGuard, req)));
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAnyAuthority('SECURITY_GUARD','SECURITY_MANAGE')")
    @Operation(summary = "Proposed guard accepts the swap request",
            description = """
               Moves status from PENDING to PROPOSED_ACCEPTED.
               Only the guard named as proposedGuardId can call this.
               """)
    public ResponseEntity<ApiResponse<ShiftSwapResponse>> acceptSwap(@PathVariable UUID id) {
        child(za.co.handyflow.platform.security.application.internal.SiteScopeService.Kind.SWAP, id);
        TenantId tenantId       = TenantContext.getTenantIdAsObject();
        UUID     acceptingGuard = TenantContext.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(
                swapService.acceptSwap(tenantId, id, acceptingGuard)));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('SECURITY_ROSTER_MANAGE')")
    @Operation(summary = "Supervisor approves the swap",
            description = """
               Runs full validation (guard status, PSiRA, overlap) then re-assigns
               the shift.  If validation fails, the swap is still approved and the
               supervisor is shown the validation notes — the supervisor makes the
               final call, the system doesn't auto-reject.
               """)
    public ResponseEntity<ApiResponse<ShiftSwapResponse>> approveSwap(
            @PathVariable UUID id,
            @RequestBody(required = false) SwapActionRequest req) {
        child(za.co.handyflow.platform.security.application.internal.SiteScopeService.Kind.SWAP, id);
        TenantId tenantId    = TenantContext.getTenantIdAsObject();
        UUID     supervisorId = TenantContext.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(
                swapService.approveSwap(tenantId, id, supervisorId,
                        req != null ? req : new SwapActionRequest(null))));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('SECURITY_ROSTER_MANAGE')")
    @Operation(summary = "Supervisor rejects the swap request")
    public ResponseEntity<ApiResponse<ShiftSwapResponse>> rejectSwap(
            @PathVariable UUID id,
            @Valid @RequestBody SwapActionRequest req) {
        child(za.co.handyflow.platform.security.application.internal.SiteScopeService.Kind.SWAP, id);
        TenantId tenantId    = TenantContext.getTenantIdAsObject();
        UUID     supervisorId = TenantContext.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(
                swapService.rejectSwap(tenantId, id, supervisorId, req)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('SECURITY_GUARD','SECURITY_MANAGE')")
    @Operation(summary = "Requesting guard cancels their swap request",
            description = "Can only be done by the guard who created it, and only while PENDING or PROPOSED_ACCEPTED.")
    public ResponseEntity<ApiResponse<ShiftSwapResponse>> cancelSwap(@PathVariable UUID id) {
        child(za.co.handyflow.platform.security.application.internal.SiteScopeService.Kind.SWAP, id);
        TenantId tenantId       = TenantContext.getTenantIdAsObject();
        UUID     requestingGuard = TenantContext.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(
                swapService.cancelSwap(tenantId, id, requestingGuard)));
    }
}