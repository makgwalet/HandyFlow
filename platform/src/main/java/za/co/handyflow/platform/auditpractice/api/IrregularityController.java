package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.IrregularityService;
import za.co.handyflow.platform.auditpractice.application.internal.IrregularityService.Matter;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Register of suspected reportable irregularities and non-compliance, with the dates reports are sent. */
@RestController("auditPracticeIrregularityController")
@RequestMapping("/api/v1/audit-practice")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Irregularities")
public class IrregularityController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final IrregularityService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/irregularities") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Matter>>> open() { return ok(service.open(tenant())); }

    @GetMapping("/engagements/{id}/irregularities") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Matter>>> list(@PathVariable UUID id) { return ok(service.forEngagement(tenant(), id)); }

    @PostMapping("/engagements/{id}/irregularities") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Matter>> create(@PathVariable UUID id, @RequestBody IrregularityService.CreateBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Recorded", service.create(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/irregularities/{rid}/conclude") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Matter>> conclude(@PathVariable UUID rid, @RequestBody IrregularityService.NoteBody b) { return ok(service.conclude(tenant(), rid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/irregularities/{rid}/first-report") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Matter>> first(@PathVariable UUID rid, @RequestBody IrregularityService.DateBody b) { return ok(service.firstReport(tenant(), rid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/irregularities/{rid}/board-notice") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Matter>> board(@PathVariable UUID rid, @RequestBody IrregularityService.DateBody b) { return ok(service.boardNotice(tenant(), rid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/irregularities/{rid}/second-report") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Matter>> second(@PathVariable UUID rid, @RequestBody IrregularityService.SecondBody b) { return ok(service.secondReport(tenant(), rid, b, TenantContext.getCurrentUserId())); }
}
