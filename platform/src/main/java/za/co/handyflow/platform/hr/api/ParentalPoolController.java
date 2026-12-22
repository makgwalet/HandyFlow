package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.ParentalPoolService;
import za.co.handyflow.platform.hr.dto.ParentalPoolDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Parental leave shared between two parents. Seeing it is for HR; setting it up needs HR management, and putting days on a balance also needs the leave adjustment right. */
@RestController
@RequestMapping("/api/v1/hr/parental-pools")
@RequiredArgsConstructor
@Tag(name = "Parental leave pools", description = "A pool of days shared between two parents, put on each balance by HR")
public class ParentalPoolController {

    private static final String MANAGE = "hasAuthority('HR_MANAGE')";
    private static final String APPLY = "hasAuthority('HR_MANAGE') and hasAuthority('LEAVE_ADJUST')";

    private final ParentalPoolService pools;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('HR_MANAGE','HR_READ')")
    @Operation(summary = "The pools, with each parent's share and what is left")
    public ResponseEntity<ApiResponse<ParentalPoolDtos.View>> view() {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(pools.view(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAnyAuthority('HR_MANAGE','HR_READ')")
    @Operation(summary = "Everything done to one pool, with who and why")
    public ResponseEntity<ApiResponse<List<ParentalPoolDtos.Event>>> history(@PathVariable UUID id) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(pools.history(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize(MANAGE)
    @Operation(summary = "Start a pool: a label and the number of days the family may take between them")
    public ResponseEntity<ApiResponse<Map<String, UUID>>> create(@RequestBody ParentalPoolDtos.CreateRequest req, Principal principal) {
        UUID id = pools.create(TenantContext.getTenantIdAsObject(), req, user(principal));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Pool started", Map.of("id", id)));
    }

    @PutMapping("/{id}/total")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Change the pool's days (never below what the parents already hold)")
    public ResponseEntity<ApiResponse<Void>> total(@PathVariable UUID id, @RequestBody ParentalPoolDtos.TotalRequest req, Principal principal) {
        pools.setTotal(TenantContext.getTenantIdAsObject(), id, req, user(principal));
        return ResponseEntity.ok(ApiResponse.success("Pool changed", null));
    }

    @PutMapping("/{id}/shares")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Give one parent a share of the pool (at most two people in a pool)")
    public ResponseEntity<ApiResponse<Void>> allocate(@PathVariable UUID id, @RequestBody ParentalPoolDtos.AllocateRequest req, Principal principal) {
        pools.allocate(TenantContext.getTenantIdAsObject(), id, req, user(principal));
        return ResponseEntity.ok(ApiResponse.success("Share saved", null));
    }

    @PostMapping("/{id}/shares/{employeeId}/put-on-balance")
    @PreAuthorize(APPLY)
    @Operation(summary = "Put the share not yet there on the person's parental leave balance, as a dated adjustment")
    public ResponseEntity<ApiResponse<Map<String, BigDecimal>>> apply(@PathVariable UUID id, @PathVariable UUID employeeId, @RequestBody ParentalPoolDtos.ActionRequest req, Principal principal) {
        BigDecimal days = pools.putOnBalance(TenantContext.getTenantIdAsObject(), id, employeeId, req, user(principal));
        return ResponseEntity.ok(ApiResponse.success("Days put on the balance", Map.of("days", days)));
    }

    @PostMapping("/{id}/close")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Close a pool: no further shares or days")
    public ResponseEntity<ApiResponse<Void>> close(@PathVariable UUID id, @RequestBody ParentalPoolDtos.ActionRequest req, Principal principal) {
        pools.close(TenantContext.getTenantIdAsObject(), id, req, user(principal));
        return ResponseEntity.ok(ApiResponse.success("Pool closed", null));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
