package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.TieOutService;
import za.co.handyflow.platform.auditpractice.application.internal.TieOutService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The firm's tick marks and the tie-outs of an engagement. */
@RestController("auditPracticeTieOutController")
@RequestMapping("/api/v1/audit-practice")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Tick marks and tie-outs")
public class TieOutController {

    public record ActiveBody(boolean active) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final TieOutService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("externalaudit");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/tick-marks") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Tick>>> ticks() { return ok(service.ticks(tenant())); }

    @PostMapping("/tick-marks") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Tick>>> addTick(@RequestBody TickBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Tick mark added", service.addTick(tenant(), b, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/tick-marks/{tid}/active") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Tick>>> tickActive(@PathVariable UUID tid, @RequestBody ActiveBody b) { return ok(service.setTickActive(tenant(), tid, b.active())); }

    @GetMapping("/engagements/{id}/tieouts") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id)); }

    @PostMapping("/engagements/{id}/tieouts") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> create(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Tie-out recorded", service.create(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/engagements/{id}/tieouts/{tid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> edit(@PathVariable UUID id, @PathVariable UUID tid, @RequestBody Body b) { return ok(service.edit(tenant(), id, tid, b, TenantContext.getCurrentUserId())); }

    @DeleteMapping("/engagements/{id}/tieouts/{tid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> delete(@PathVariable UUID id, @PathVariable UUID tid) { return ok(service.delete(tenant(), id, tid)); }
}
