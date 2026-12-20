package za.co.handyflow.platform.pos.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.pos.application.internal.PosDeviceSecrets;
import za.co.handyflow.platform.pos.application.internal.PosOfflineService;
import za.co.handyflow.platform.pos.application.internal.PosOfflineSnapshotService;
import za.co.handyflow.platform.pos.application.internal.PosOfflineSyncService;
import za.co.handyflow.platform.pos.dto.PosOfflineDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Offline selling settings and the register of tills (O2). Reading is for anyone who reads POS; changing needs the administrator. */
@RestController
@RequestMapping("/api/v1/pos/offline")
@RequiredArgsConstructor
@Tag(name = "POS & Stock", description = "Point of sale, inventory management and purchase orders")
public class PosOfflineController {

    private final PosOfflineService service;
    private final PosOfflineSnapshotService snapshots;
    private final PosOfflineSyncService syncService;
    private final PosDeviceSecrets deviceSecrets;

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Offline selling settings. `ready` is true only when it is on and every limit is set")
    public ResponseEntity<ApiResponse<SettingsView>> settings() {
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Save offline selling settings. Switching on needs all four limits; there are no defaults")
    public ResponseEntity<ApiResponse<SettingsView>> saveSettings(@RequestBody SaveSettings req) {
        return ResponseEntity.ok(ApiResponse.success("Saved",
                service.saveSettings(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/devices")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Tills registered to sell offline")
    public ResponseEntity<ApiResponse<List<DeviceView>>> devices() {
        return ResponseEntity.ok(ApiResponse.success(service.devices(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/devices")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Register a till (its id from the till's Settings) with its own 2 to 8 character code")
    public ResponseEntity<ApiResponse<DeviceView>> register(@RequestBody RegisterDevice req) {
        return ResponseEntity.ok(ApiResponse.success("Till registered",
                service.register(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/devices/{id}/revoke")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Revoke a till: its uploads are no longer accepted. Needs a reason")
    public ResponseEntity<ApiResponse<DeviceView>> revoke(@PathVariable UUID id, @RequestBody RevokeDevice req) {
        return ResponseEntity.ok(ApiResponse.success("Till revoked",
                service.revoke(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/snapshot")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "The price list for offline selling: sellable items with price, VAT, class and stock as of now, and a version. Pass `since` to skip the items when nothing changed")
    public ResponseEntity<ApiResponse<Snapshot>> snapshot(@RequestParam(required = false) String since) {
        return ResponseEntity.ok(ApiResponse.success(snapshots.snapshot(TenantContext.getTenantIdAsObject(), since)));
    }

    @PostMapping("/sync")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Receive sales made offline. Each is answered on its own: ACCEPTED, DUPLICATE, EXCEPTION (kept for a manager) or REJECTED. A sale is never lost")
    public ResponseEntity<ApiResponse<SyncResponse>> sync(@RequestBody SyncRequest req,
                                                          @RequestHeader(value = "X-Pos-Device-Secret", required = false) String deviceSecret) {
        return ResponseEntity.ok(ApiResponse.success(syncService.sync(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(),
                TenantContext.getCurrentUserName(), req, deviceSecret)));
    }

    @PostMapping("/devices/{id}/secret")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Issue a new secret for a till. It is shown once; the till sends it as the X-Pos-Device-Secret header on every upload. An earlier secret stops working")
    public ResponseEntity<ApiResponse<PosDeviceSecrets.Issued>> issueSecret(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Secret issued. Copy it now: it cannot be shown again",
                deviceSecrets.issue(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/exceptions")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Offline sales waiting for a manager, and refused ones, newest first (at most 200)")
    public ResponseEntity<ApiResponse<List<ExceptionRow>>> exceptions() {
        return ResponseEntity.ok(ApiResponse.success(syncService.exceptions(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/exceptions/{id}/dismiss")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Record that a manager dealt with an exception. Needs a note. Makes no sale and moves no stock or cash")
    public ResponseEntity<ApiResponse<Boolean>> dismiss(@PathVariable UUID id, @RequestBody DismissRequest req) {
        syncService.dismiss(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.note(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Recorded", true));
    }

    @PostMapping("/exceptions/{id}/post")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Post a held offline sale as the till made it (cash, its own prices), in the till's open shift. Needs a note. Done once")
    public ResponseEntity<ApiResponse<PostResult>> post(@PathVariable UUID id, @RequestBody DismissRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Posted", syncService.post(TenantContext.getTenantIdAsObject(), id,
                req == null ? null : req.note(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }
}
