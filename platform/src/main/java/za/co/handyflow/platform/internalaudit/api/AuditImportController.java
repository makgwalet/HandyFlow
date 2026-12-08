package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditImportService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditImportService.Batch;
import za.co.handyflow.platform.internalaudit.application.internal.AuditImportService.Preview;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/imports")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Data imports", description = "Journals and bank payments imported from a CSV file, read by the company's own monitoring rules")
public class AuditImportController {
    private final AuditImportService service;
    private final FeatureGuard featureGuard;

    public record ImportRequest(String kind, String fileName, String csv, String note) {}
    public record BatchesView(List<Batch> batches, String notice) {}

    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")); }
    private ResponseEntity<ApiResponse<BatchesView>> ok(List<Batch> b) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(new BatchesView(b, service.notice()))); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "The files imported so far")
    public ResponseEntity<ApiResponse<BatchesView>> list() { return ok(service.batches(tenant())); }

    @PostMapping("/preview")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_MONITORING_MANAGE')")
    @Operation(summary = "Read a CSV file and report what it would import, with every problem named. Nothing is stored.")
    public ResponseEntity<ApiResponse<Preview>> preview(@RequestBody ImportRequest req) {
        featureGuard.requireModule("internal-audit");
        return ResponseEntity.ok(ApiResponse.success(service.preview(req.kind(), req.csv(), today())));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_MONITORING_MANAGE')")
    @Operation(summary = "Import a CSV file of journals or bank payments. All or nothing: one bad row stops the file.")
    public ResponseEntity<ApiResponse<BatchesView>> commit(@RequestBody ImportRequest req) {
        featureGuard.requireModule("internal-audit");
        return ok(service.commit(tenant(), req.kind(), req.fileName(), req.csv(), req.note(), TenantContext.getCurrentUserId(), today()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE', 'AUDIT_MONITORING_MANAGE')")
    @Operation(summary = "Remove an imported file and its rows. Alerts already filed from it stay.")
    public ResponseEntity<ApiResponse<BatchesView>> remove(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ok(service.remove(tenant(), id));
    }
}
