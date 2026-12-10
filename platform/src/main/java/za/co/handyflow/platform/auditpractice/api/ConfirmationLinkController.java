package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.ConfirmationLinkService;
import za.co.handyflow.platform.auditpractice.application.internal.ConfirmationLinkService.*;
import za.co.handyflow.platform.auditpractice.application.internal.ConfirmationPublicService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Confirmation links: the firm's side (logged in) and the page the other party answers on (no login). */
@RestController("auditPracticeConfirmationLinkController")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Confirmation network")
public class ConfirmationLinkController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String FIRM = "/api/v1/audit-practice/engagements/{id}/confirmation-links";

    private final ConfirmationLinkService service;
    private final ConfirmationPublicService publicService;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping(FIRM) @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id)); }

    @PostMapping(FIRM + "/{cid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Created>> create(@PathVariable UUID id, @PathVariable UUID cid, @RequestBody(required = false) CreateBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Link made", service.create(tenant(), id, cid, b, TenantContext.getCurrentUserId())));
    }

    @PostMapping(FIRM + "/{cid}/{lid}/revoke") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> revoke(@PathVariable UUID id, @PathVariable UUID cid, @PathVariable UUID lid) { return ok(service.revoke(tenant(), id, cid, lid)); }

    @PostMapping(FIRM + "/{cid}/responses/{rid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> review(@PathVariable UUID id, @PathVariable UUID cid, @PathVariable UUID rid, @RequestBody ReviewBody b) {
        return ok(service.review(tenant(), id, cid, rid, b, TenantContext.getCurrentUserId()));
    }

    @GetMapping("/api/v1/audit-practice/public/confirmations/{token}")
    public ResponseEntity<ApiResponse<ConfirmationPublicService.View>> view(@PathVariable String token) { return ok(publicService.view(token)); }

    @PostMapping("/api/v1/audit-practice/public/confirmations/{token}")
    public ResponseEntity<ApiResponse<ConfirmationPublicService.View>> answer(@PathVariable String token, @RequestBody ConfirmationPublicService.AnswerBody b) {
        return ResponseEntity.ok(ApiResponse.success("Thank you, your answer has been received", publicService.answer(token, b)));
    }
}
