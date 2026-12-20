package za.co.handyflow.platform.pos.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.pos.application.internal.PosPromotionService;
import za.co.handyflow.platform.pos.application.internal.PosPromotionService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** POS-9c: promotions v1. Managers keep them. The server applies them in every sale and price check. */
@RestController
@RequestMapping("/api/v1/pos/promotions")
@RequiredArgsConstructor
@Tag(name = "POS Promotions")
public class PosPromotionController {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private final PosPromotionService service;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('POS_READ','POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Promotions (at most 200), those running today marked")
    public ResponseEntity<ApiResponse<List<View>>> list() {
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), LocalDate.now(SAST))));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Make a promotion: a percentage off, from a start day, optionally to an end day, optionally from a smallest quantity, for chosen items or all items")
    public ResponseEntity<ApiResponse<View>> create(@RequestBody Save req) {
        return ResponseEntity.ok(ApiResponse.success("Promotion saved", service.create(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), req, LocalDate.now(SAST))));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Change a promotion. Sales already made keep their discount")
    public ResponseEntity<ApiResponse<View>> update(@PathVariable UUID id, @RequestBody Save req) {
        return ResponseEntity.ok(ApiResponse.success("Promotion saved", service.update(TenantContext.getTenantIdAsObject(), id, req, LocalDate.now(SAST))));
    }

    @PostMapping("/{id}/stop")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Switch a promotion off")
    public ResponseEntity<ApiResponse<View>> stop(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Promotion stopped", service.stop(TenantContext.getTenantIdAsObject(), id, LocalDate.now(SAST))));
    }
}
