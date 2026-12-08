package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditMonitoringSettingsService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditMonitoringSettingsService.View;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringSettingsRules.Settings;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

@RestController
@RequestMapping("/api/v1/internal-audit/monitoring/settings")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Monitoring settings", description = "The company's own thresholds and which monitoring rules run")
public class AuditMonitoringSettingsController {
    private final AuditMonitoringSettingsService service;
    private final FeatureGuard featureGuard;

    public record SettingsRequest(BigDecimal threshold, Integer backdatedDays, Integer duplicateWindowDays, Integer lookbackDays, List<String> disabledRules) {}

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Saved thresholds and which rules are on, next to the built-in values")
    public ResponseEntity<ApiResponse<View>> get() { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject()))); }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ADMIN','AUDIT_MONITORING_MANAGE')")
    @Operation(summary = "Save the settings. A null value goes back to the built-in one. A rule listed as disabled is not run; alerts already raised are kept. Used by manual and scheduled scans.")
    public ResponseEntity<ApiResponse<View>> save(@RequestBody SettingsRequest r) {
        featureGuard.requireModule("internal-audit");
        Set<String> off = r.disabledRules() == null ? Set.of() : new TreeSet<>(r.disabledRules());
        return ResponseEntity.ok(ApiResponse.success(service.save(TenantContext.getTenantIdAsObject(), new Settings(r.threshold(), r.backdatedDays(), r.duplicateWindowDays(), r.lookbackDays(), off), TenantContext.getCurrentUserId())));
    }
}
