package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeAssetService;
import za.co.handyflow.platform.creative.application.internal.CreativeFileRules;
import za.co.handyflow.platform.creative.application.internal.CreativeService;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative/assets")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Asset library with immutable versions")
public class CreativeAssetController {

    private final CreativeAssetService assets;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "Search the library by text, tag, kind, job or customer (newest 500 assets)")
    public ResponseEntity<ApiResponse<List<AssetResponse>>> list(@RequestParam(required = false) String q, @RequestParam(required = false) String tag,
                                                                 @RequestParam(required = false) String kind, @RequestParam(required = false) UUID jobId,
                                                                 @RequestParam(required = false) UUID customerId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(assets.list(TenantContext.getTenantIdAsObject(), q, tag, kind, jobId, customerId)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    public ResponseEntity<ApiResponse<AssetResponse>> get(@PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(assets.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<AssetResponse>> create(@Valid @RequestBody CreateAssetRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(assets.create(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<AssetResponse>> update(@PathVariable UUID id, @Valid @RequestBody UpdateAssetRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(assets.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/{id}/versions")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    @Operation(summary = "Add a new version. Earlier versions are never changed.")
    public ResponseEntity<ApiResponse<AssetResponse>> addVersion(@PathVariable UUID id, @Valid @RequestBody AddAssetVersionRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(assets.addVersion(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/{id}/versions/{versionNumber}/file")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    public ResponseEntity<byte[]> file(@PathVariable UUID id, @PathVariable int versionNumber) {
        featureGuard.requireModule("creative");
        CreativeService.ProofFile file = assets.file(TenantContext.getTenantIdAsObject(), id, versionNumber);
        boolean inline = CreativeFileRules.inlineAllowed(file.fileName());
        ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(file.fileName(), java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(file.content());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        featureGuard.requireModule("creative");
        assets.delete(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Asset removed", null));
    }
}
