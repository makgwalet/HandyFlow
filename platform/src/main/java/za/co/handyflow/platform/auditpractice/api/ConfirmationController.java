package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.ConfirmationService;
import za.co.handyflow.platform.auditpractice.application.internal.ConfirmationService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The register of external confirmations of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/confirmations")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Confirmations")
public class ConfirmationController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final ConfirmationService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> add(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Confirmation added", service.add(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{cid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> edit(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody Body b) { return ok(service.edit(tenant(), id, cid, b)); }

    @PostMapping("/{cid}/send") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> send(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody SendBody b) { return ok(service.send(tenant(), id, cid, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/{cid}/reply") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> reply(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody ReplyBody b) { return ok(service.reply(tenant(), id, cid, b)); }

    @PostMapping("/{cid}/no-reply") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> noReply(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody NoteBody b) { return ok(service.noReply(tenant(), id, cid, b.note())); }

    @PostMapping("/{cid}/cancel") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> cancel(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody NoteBody b) { return ok(service.cancel(tenant(), id, cid, b.note())); }
}
