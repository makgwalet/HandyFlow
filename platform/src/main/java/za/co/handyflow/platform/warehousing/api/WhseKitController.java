package za.co.handyflow.platform.warehousing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.warehousing.application.internal.WhseKitService;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Kitting: recipes for kit items, and kit builds that turn components into finished kits. */
@RestController
@RequestMapping("/api/v1/warehousing/kitting")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Kitting", description = "Kit recipes and kit builds")
public class WhseKitController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String RECIPE = "hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String UNBUILD = "hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String BUILD = "hasAnyAuthority('WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhseKitService service;
    private final FeatureGuard featureGuard;

    public record RecipeLineRequest(@NotNull UUID componentItemId, @NotNull BigDecimal qtyPerKit) {}
    public record RecipeRequest(@NotNull UUID clientId, @NotNull UUID kitItemId, @NotNull List<@Valid RecipeLineRequest> lines) {}
    public record ActiveRequest(boolean active) {}
    public record PickRequest(@NotNull UUID componentItemId, UUID lotId, @NotNull UUID locationId, @NotNull BigDecimal qty) {}
    public record ReturnRequest(@NotNull UUID componentItemId, UUID lotId, @NotNull UUID locationId) {}
    public record UnbuildRequest(@NotNull BigDecimal kits, @NotNull UUID fromLocationId, String notes, @NotNull List<@Valid ReturnRequest> returns) {}
    public record BuildRequest(@NotNull UUID recipeId, @NotNull BigDecimal kits, @NotNull UUID kitLocationId, String notes, @NotNull List<@Valid PickRequest> picks) {}

    @GetMapping("/recipes")
    @PreAuthorize(READ)
    @Operation(summary = "Kit recipes (at most 500), optionally for one client")
    public ResponseEntity<ApiResponse<List<WhseKitService.Recipe>>> recipes(@RequestParam(required = false) UUID clientId) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.recipes(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/recipes")
    @PreAuthorize(RECIPE)
    @Operation(summary = "Create the recipe for a kit item, or replace its components. Past builds keep what they used. Not for serial-tracked or lot-tracked kit items. Audited")
    public ResponseEntity<ApiResponse<WhseKitService.Recipe>> saveRecipe(@Valid @RequestBody RecipeRequest req) {
        featureGuard.requireModule("warehousing");
        List<WhseKitService.NewRecipeLine> lines = req.lines().stream().map(l -> new WhseKitService.NewRecipeLine(l.componentItemId(), l.qtyPerKit())).toList();
        return ResponseEntity.ok(ApiResponse.success("Recipe saved", service.saveRecipe(TenantContext.getTenantIdAsObject(), req.clientId(), req.kitItemId(), lines, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/recipes/{id}/active")
    @PreAuthorize(RECIPE)
    @Operation(summary = "Switch a recipe on or off. A recipe that is off cannot be built. Audited")
    public ResponseEntity<ApiResponse<WhseKitService.Recipe>> setActive(@PathVariable UUID id, @RequestBody ActiveRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.setActive(TenantContext.getTenantIdAsObject(), id, req.active(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/builds")
    @PreAuthorize(READ)
    @Operation(summary = "Kit builds, newest first (at most 200), with the components each one used")
    public ResponseEntity<ApiResponse<List<WhseKitService.Build>>> builds() {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.builds(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/builds/{id}")
    @PreAuthorize(READ)
    @Operation(summary = "One kit build")
    public ResponseEntity<ApiResponse<WhseKitService.Build>> build(@PathVariable UUID id) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.build(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/builds")
    @PreAuthorize(BUILD)
    @Operation(summary = "Build whole kits: the picked components (exactly what the recipe needs, good unallocated stock, one warehouse) leave their locations and the kits arrive at the chosen location. All or nothing")
    public ResponseEntity<ApiResponse<WhseKitService.Build>> build(@Valid @RequestBody BuildRequest req) {
        featureGuard.requireModule("warehousing");
        List<WhseKitService.NewPick> picks = req.picks().stream().map(p -> new WhseKitService.NewPick(p.componentItemId(), p.lotId(), p.locationId(), p.qty())).toList();
        return ResponseEntity.ok(ApiResponse.success("Kits built", service.build(TenantContext.getTenantIdAsObject(), req.recipeId(), req.kits(), req.kitLocationId(), req.notes(), picks, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/unbuilds")
    @PreAuthorize(READ)
    @Operation(summary = "Kit un-builds (kits taken apart), newest first (at most 200), with the components returned")
    public ResponseEntity<ApiResponse<List<WhseKitService.Unbuild>>> unbuilds() {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.unbuilds(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/builds/{id}/unbuild")
    @PreAuthorize(UNBUILD)
    @Operation(summary = "Take part or all of a finished build apart: the kits leave a location and each component returns, in its own lot, to a chosen location, in the proportion the build used it. One warehouse, all or nothing. The build is never changed")
    public ResponseEntity<ApiResponse<WhseKitService.Unbuild>> unbuild(@PathVariable UUID id, @Valid @RequestBody UnbuildRequest req) {
        featureGuard.requireModule("warehousing");
        List<WhseKitService.NewReturn> returns = req.returns().stream().map(r -> new WhseKitService.NewReturn(r.componentItemId(), r.lotId(), r.locationId())).toList();
        return ResponseEntity.ok(ApiResponse.success("Kits taken apart", service.unbuild(TenantContext.getTenantIdAsObject(), id, req.kits(), req.fromLocationId(), req.notes(), returns, TenantContext.getCurrentUserId())));
    }
}
