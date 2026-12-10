package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.AccessLogService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Who opened workpapers and downloaded reports. Reading the log needs the manage permission; reporting a download needs the same permission as the report. */
@RestController("auditPracticeAccessLogController")
@RequestMapping("/api/v1/audit-practice/access-log")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Access log")
public class AccessLogController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    public record ExportBody(String entityType, UUID engagementId) {}

    private final AccessLogService service;
    private final FeatureGuard featureGuard;

    @GetMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<AccessLogService.Entry>>> list(@RequestParam(required = false) UUID engagementId, @RequestParam(required = false) Integer limit) {
        featureGuard.requireModule("auditpractice");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), engagementId, limit)));
    }

    /** Reports that the browser built and saved a report file. The time report is the manage-only one, so it is checked in the method. */
    @PostMapping("/exports") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Void>> exported(@RequestBody ExportBody b, Authentication auth) {
        featureGuard.requireModule("auditpractice");
        if ("TIME_REPORT".equals(b.entityType()) && !canManage(auth)) throw new AccessDeniedException("The time report needs the manage permission");
        service.recordExport(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), b.entityType(), b.engagementId());
        return ResponseEntity.ok(ApiResponse.success("Logged", null));
    }

    private static boolean canManage(Authentication auth) {
        if (auth == null) return false;
        for (GrantedAuthority a : auth.getAuthorities()) {
            if ("AUDITPRACTICE_MANAGE".equals(a.getAuthority()) || "AUDITPRACTICE_ADMIN".equals(a.getAuthority())) return true;
        }
        return false;
    }
}
