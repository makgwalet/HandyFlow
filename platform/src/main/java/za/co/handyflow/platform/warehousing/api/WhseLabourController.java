package za.co.handyflow.platform.warehousing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.warehousing.application.internal.WhseLabourService;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Warehouse labour time: timers per worker and task type, supervisor corrections, hours per day. */
@RestController
@RequestMapping("/api/v1/warehousing/labour")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Labour", description = "Worker timers and hours")
public class WhseLabourController {

    private static final String WORKER = "hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String MANAGER = "hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhseLabourService service;
    private final FeatureGuard featureGuard;

    public record StartRequest(@NotNull UUID warehouseId, @NotNull String taskType) {}
    public record CorrectionRequest(@NotNull UUID warehouseId, @NotNull UUID userId, @NotNull LocalDate date, @NotNull String taskType, @NotNull Integer minutes, @NotNull String reason, String zone) {}

    @GetMapping("/mine")
    @PreAuthorize(WORKER)
    @Operation(summary = "My running timer (null when none)")
    public ResponseEntity<ApiResponse<WhseLabourService.Timer>> mine() {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.mine(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/start")
    @PreAuthorize(WORKER)
    @Operation(summary = "Start my timer for a task type (one running timer per worker). Audited")
    public ResponseEntity<ApiResponse<WhseLabourService.Timer>> start(@Valid @RequestBody StartRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Started", service.start(TenantContext.getTenantIdAsObject(), req.warehouseId(), req.taskType(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{timerId}/stop")
    @PreAuthorize(WORKER)
    @Operation(summary = "Stop a timer: my own, or anyone's for a manager. Audited")
    public ResponseEntity<ApiResponse<WhseLabourService.Timer>> stop(@PathVariable UUID timerId) {
        featureGuard.requireModule("warehousing");
        boolean manager = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("WAREHOUSING_MANAGE") || a.getAuthority().equals("WAREHOUSING_ADMIN"));
        return ResponseEntity.ok(ApiResponse.success("Stopped", service.stop(TenantContext.getTenantIdAsObject(), timerId, TenantContext.getCurrentUserId(), manager)));
    }

    @GetMapping("/report/mine")
    @PreAuthorize(WORKER)
    @Operation(summary = "My hours per day and task type")
    public ResponseEntity<ApiResponse<WhseLabourService.Report>> myReport(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                                          @RequestParam(required = false) String zone) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.report(TenantContext.getTenantIdAsObject(), from, to, zone, null, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/report")
    @PreAuthorize(MANAGER)
    @Operation(summary = "Hours per worker, day and task type, with the timers still running")
    public ResponseEntity<ApiResponse<WhseLabourService.Report>> report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                                        @RequestParam(required = false) String zone,
                                                                        @RequestParam(required = false) UUID warehouseId) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.report(TenantContext.getTenantIdAsObject(), from, to, zone, warehouseId, null)));
    }

    @GetMapping("/workers")
    @PreAuthorize(MANAGER)
    @Operation(summary = "Active users by name, for choosing whose time to correct")
    public ResponseEntity<ApiResponse<List<WhseLabourService.Worker>>> workers() {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.workers(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/corrections")
    @PreAuthorize(MANAGER)
    @Operation(summary = "Add a correction (plus or minus minutes, with a reason) to a worker's day. Closed timers are not edited. Audited")
    public ResponseEntity<ApiResponse<Map<String, UUID>>> correct(@Valid @RequestBody CorrectionRequest req) {
        featureGuard.requireModule("warehousing");
        UUID id = service.correct(TenantContext.getTenantIdAsObject(), req.warehouseId(), req.userId(), req.date(), req.taskType(), req.minutes(), req.reason(), req.zone(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Saved", Map.of("id", id)));
    }
}
