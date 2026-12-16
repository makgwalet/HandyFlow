package za.co.handyflow.platform.pos.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.pos.application.internal.PosTillService;
import za.co.handyflow.platform.pos.dto.CreateTillRequest;
import za.co.handyflow.platform.pos.dto.SetMultiTillRequest;
import za.co.handyflow.platform.pos.dto.TillResponse;
import za.co.handyflow.platform.pos.dto.UpdateTillRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Tills (named counters). Anyone who can read POS may list them; only an administrator changes them. */
@RestController
@RequestMapping("/api/v1/pos/tills")
@RequiredArgsConstructor
@Tag(name = "POS & Stock", description = "Point of sale, inventory management and purchase orders")
public class PosTillController {

    private final PosTillService service;

    @GetMapping
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "List tills")
    public ResponseEntity<ApiResponse<List<TillResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Add a till")
    public ResponseEntity<ApiResponse<TillResponse>> create(@RequestBody CreateTillRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Till added", service.create(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Rename or retire a till. A till with an open cash session cannot be retired")
    public ResponseEntity<ApiResponse<TillResponse>> update(@PathVariable UUID id, @RequestBody UpdateTillRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Till updated", service.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/multi-till")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Turn several tills on or off. No effect on sales until a later step")
    public ResponseEntity<ApiResponse<Boolean>> setMultiTill(@RequestBody SetMultiTillRequest req) {
        return ResponseEntity.ok(ApiResponse.success(
                service.setMultiTill(TenantContext.getTenantIdAsObject(), req.enabled(), TenantContext.getCurrentUserId())));
    }
}
