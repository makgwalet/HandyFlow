package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.internalaudit.application.internal.AuditDisposalService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditDisposalService.Decision;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/retention/disposal")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Disposal decisions", description = "Recorded decisions to dispose of records past retention. Nothing is deleted by the software.")
public class AuditDisposalController {
    private final AuditDisposalService service;
    private final FeatureGuard featureGuard;

    public record DisposalRequest(UUID engagementId, String reason) {}
    public record DecisionBody(String note) {}

    private ResponseEntity<ApiResponse<List<Decision>>> ok(List<Decision> d) { return ResponseEntity.ok(ApiResponse.success(d)); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Disposal requests and decisions. " + "Nothing is deleted by the software.")
    public ResponseEntity<ApiResponse<List<Decision>>> list() {
        featureGuard.requireModule("internal-audit");
        return ok(service.list(TenantContext.getTenantIdAsObject()));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE', 'AUDIT_MANAGE')")
    @Operation(summary = "Put a closed engagement past retention forward for disposal. Needs a reason.")
    public ResponseEntity<ApiResponse<List<Decision>>> request(@RequestBody DisposalRequest req) {
        featureGuard.requireModule("internal-audit");
        return ok(service.request(TenantContext.getTenantIdAsObject(), req.engagementId(), req.reason(), TenantContext.getCurrentUserId(), LocalDate.now(ZoneId.of("Africa/Johannesburg"))));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Approve a disposal request. Refused while a legal hold applies. Approving your own request needs a reason.")
    public ResponseEntity<ApiResponse<List<Decision>>> approve(@PathVariable UUID id, @RequestBody(required = false) DecisionBody body) {
        featureGuard.requireModule("internal-audit");
        return ok(service.decide(TenantContext.getTenantIdAsObject(), id, true, body == null ? null : body.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Reject a disposal request, with a reason")
    public ResponseEntity<ApiResponse<List<Decision>>> reject(@PathVariable UUID id, @RequestBody DecisionBody body) {
        featureGuard.requireModule("internal-audit");
        return ok(service.decide(TenantContext.getTenantIdAsObject(), id, false, body.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE', 'AUDIT_MANAGE')")
    @Operation(summary = "Withdraw your own open disposal request")
    public ResponseEntity<ApiResponse<List<Decision>>> withdraw(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        return ok(service.withdraw(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId()));
    }
}
