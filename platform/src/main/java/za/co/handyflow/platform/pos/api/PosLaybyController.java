package za.co.handyflow.platform.pos.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.pos.application.internal.PosLaybyService;
import za.co.handyflow.platform.pos.application.internal.PosLaybyService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** POS-9b: layby. Off until a POS administrator turns it on (settings). */
@RestController
@RequestMapping("/api/v1/pos/laybys")
@RequiredArgsConstructor
@Tag(name = "POS Layby")
public class PosLaybyController {

    private final PosLaybyService service;

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Layby settings: on or off, cancellation fee, longest term, smallest deposit")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Change layby settings. Recorded in the settings history")
    public ResponseEntity<ApiResponse<Settings>> updateSettings(@RequestBody Settings req) {
        return ResponseEntity.ok(ApiResponse.success(service.updateSettings(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('POS_SELL','POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Laybys, newest first (at most 200). Filter by status ACTIVE, COMPLETED or CANCELLED, or by customer")
    public ResponseEntity<ApiResponse<List<Row>>> list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID customerId) {
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status, customerId)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('POS_SELL','POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "One layby with its goods and payments")
    public ResponseEntity<ApiResponse<Detail>> detail(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.detail(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('POS_SELL','POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Start a layby: goods come out of stock, a deposit is taken. Cash needs an open shift")
    public ResponseEntity<ApiResponse<Detail>> create(@RequestBody Create req, @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        return ResponseEntity.ok(ApiResponse.success("Layby started", service.create(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), tillId, isManager(), req)));
    }

    @PostMapping("/{id}/payments")
    @PreAuthorize("hasAnyAuthority('POS_SELL','POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Take a payment on a layby")
    public ResponseEntity<ApiResponse<Detail>> pay(@PathVariable UUID id, @RequestBody Pay req, @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        return ResponseEntity.ok(ApiResponse.success("Payment recorded", service.pay(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), tillId, isManager(), id, req)));
    }

    @PostMapping("/{id}/collect")
    @PreAuthorize("hasAnyAuthority('POS_SELL','POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "The customer collects a fully paid layby: it is sold and the receipt can be printed from the sale")
    public ResponseEntity<ApiResponse<Detail>> collect(@PathVariable UUID id, @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        return ResponseEntity.ok(ApiResponse.success("Layby collected", service.collect(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), tillId, isManager(), id)));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Cancel a layby: goods go back to stock, the cancellation fee is kept and the rest is refunded. Managers only")
    public ResponseEntity<ApiResponse<Detail>> cancel(@PathVariable UUID id, @RequestBody Cancel req, @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        return ResponseEntity.ok(ApiResponse.success("Layby cancelled", service.cancel(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), tillId, isManager(), id, req)));
    }

    private static boolean isManager() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "POS_MANAGE".equals(a.getAuthority()) || "POS_ADMIN".equals(a.getAuthority()));
    }
}
