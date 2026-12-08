package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditMonitoringCustomRuleService;
import za.co.handyflow.platform.internalaudit.application.internal.CustomMonitoringRules;
import za.co.handyflow.platform.internalaudit.application.internal.AuditMonitoringCustomRuleService.RuleView;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/monitoring/custom-rules")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Monitoring rules written by the company", description = "Plain conditions over journals or bank payments. A rule never runs code; its matches are alerts for a person to look at.")
public class AuditMonitoringCustomRuleController {
    private final AuditMonitoringCustomRuleService service;
    private final za.co.handyflow.platform.internalaudit.application.internal.AuditMonitoringService monitoring;
    private final FeatureGuard featureGuard;

    public record RuleRequest(String name, String source, BigDecimal minAmount, BigDecimal maxAmount, String textContains, Boolean weekendOnly, Boolean manualOnly, String severity, Boolean enabled) {}

    private static boolean b(Boolean v) { return Boolean.TRUE.equals(v); }
    private ResponseEntity<ApiResponse<List<RuleView>>> ok(List<RuleView> v) { return ResponseEntity.ok(ApiResponse.success(v)); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<ApiResponse<List<RuleView>>> list() { featureGuard.requireModule("internal-audit"); return ok(service.list(TenantContext.getTenantIdAsObject())); }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ADMIN','AUDIT_MONITORING_MANAGE')")
    @Operation(summary = "Add a rule of the company's own. At least one condition is needed; up to 20 rules.")
    public ResponseEntity<ApiResponse<List<RuleView>>> create(@RequestBody RuleRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.create(TenantContext.getTenantIdAsObject(), r.name(), r.source(), r.minAmount(), r.maxAmount(), r.textContains(), b(r.weekendOnly()), b(r.manualOnly()), r.severity(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/preview")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ADMIN','AUDIT_MONITORING_MANAGE')")
    @Operation(summary = "What this rule would find over the usual look-back, with a few examples. Nothing is saved and no alert is filed.")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.internalaudit.application.internal.AuditMonitoringService.PreviewResult>> preview(@RequestBody RuleRequest r) {
        featureGuard.requireModule("internal-audit");
        var tenant = TenantContext.getTenantIdAsObject();
        String name = r.name() == null || r.name().isBlank() ? "Preview" : r.name();
        String problem = CustomMonitoringRules.problem(name, r.source(), r.minAmount(), r.maxAmount(), r.textContains(), b(r.weekendOnly()), b(r.manualOnly()), r.severity() == null ? "MEDIUM" : r.severity());
        if (problem != null) throw new za.co.handyflow.platform.shared.HandyFlowException(problem, org.springframework.http.HttpStatus.BAD_REQUEST, CustomMonitoringRules.INVALID_CODE);
        var rule = new CustomMonitoringRules.Rule(UUID.randomUUID(), name.trim(), r.source(), r.minAmount(), r.maxAmount(), r.textContains(), b(r.weekendOnly()), b(r.manualOnly()), r.severity() == null ? "MEDIUM" : r.severity());
        var p = monitoring.preview(tenant, java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")), rule);
        return ResponseEntity.ok(ApiResponse.success(p));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ADMIN','AUDIT_MONITORING_MANAGE')")
    public ResponseEntity<ApiResponse<List<RuleView>>> update(@PathVariable UUID id, @RequestBody RuleRequest r) {
        featureGuard.requireModule("internal-audit");
        return ok(service.update(TenantContext.getTenantIdAsObject(), id, r.name(), r.source(), r.minAmount(), r.maxAmount(), r.textContains(), b(r.weekendOnly()), b(r.manualOnly()), r.severity(), r.enabled() == null || r.enabled(), TenantContext.getCurrentUserId()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('AUDIT_MANAGE','AUDIT_ADMIN','AUDIT_MONITORING_MANAGE')")
    @Operation(summary = "Remove a rule. Alerts it already raised are kept.")
    public ResponseEntity<ApiResponse<List<RuleView>>> delete(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ok(service.delete(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId()));
    }
}
