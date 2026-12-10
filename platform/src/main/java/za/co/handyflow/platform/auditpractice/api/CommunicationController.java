package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.CommunicationService;
import za.co.handyflow.platform.auditpractice.application.internal.CommunicationService.Communication;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Management letters and communications with those charged with governance, with the points raised and the responses. */
@RestController("auditPracticeCommunicationController")
@RequestMapping("/api/v1/audit-practice/engagements/{id}/communications")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Communications")
public class CommunicationController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final CommunicationService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Communication>>> list(@PathVariable UUID id) { return ok(service.list(tenant(), id)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> create(@PathVariable UUID id, @RequestBody CommunicationService.CreateBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Draft created", service.create(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{cid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> edit(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody CommunicationService.EditBody b) { return ok(service.edit(tenant(), id, cid, b)); }

    @DeleteMapping("/{cid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Communication>>> delete(@PathVariable UUID id, @PathVariable UUID cid) { return ok(service.delete(tenant(), id, cid)); }

    @PostMapping("/{cid}/points") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> addPoint(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody CommunicationService.PointBody b) { return ok(service.addPoint(tenant(), id, cid, b)); }

    @PutMapping("/{cid}/points/{pid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> editPoint(@PathVariable UUID id, @PathVariable UUID cid, @PathVariable UUID pid, @RequestBody CommunicationService.PointBody b) { return ok(service.editPoint(tenant(), id, cid, pid, b)); }

    @DeleteMapping("/{cid}/points/{pid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> removePoint(@PathVariable UUID id, @PathVariable UUID cid, @PathVariable UUID pid) { return ok(service.removePoint(tenant(), id, cid, pid)); }

    @PostMapping("/{cid}/issue") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> issue(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody CommunicationService.IssueBody b) { return ok(service.issue(tenant(), id, cid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/{cid}/points/{pid}/response") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> response(@PathVariable UUID id, @PathVariable UUID cid, @PathVariable UUID pid, @RequestBody CommunicationService.EventBody b) {
        return ok(service.event(tenant(), id, cid, pid, "RESPONSE", b, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{cid}/points/{pid}/resolve") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> resolve(@PathVariable UUID id, @PathVariable UUID cid, @PathVariable UUID pid, @RequestBody CommunicationService.EventBody b) {
        return ok(service.event(tenant(), id, cid, pid, "RESOLVED", b, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{cid}/points/{pid}/reopen") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Communication>> reopen(@PathVariable UUID id, @PathVariable UUID cid, @PathVariable UUID pid, @RequestBody CommunicationService.EventBody b) {
        return ok(service.event(tenant(), id, cid, pid, "REOPENED", b, TenantContext.getCurrentUserId()));
    }
}
