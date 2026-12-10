package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.BusinessInviteService;
import za.co.handyflow.platform.auditpractice.application.internal.BusinessLinkService;
import za.co.handyflow.platform.auditpractice.application.internal.ClientLinkService;
import za.co.handyflow.platform.auditpractice.application.internal.ClientSharedService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Linking a firm's client to the client's own business, by consent: the firm's side and the business's side. */
@RestController("auditPracticeClientLinkController")
@RequestMapping("/api/v1/audit-practice")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Client links")
public class ClientLinkController {

    public record ReasonBody(String reason) {}
    public record CodeBody(String code) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String BUSINESS = "hasAuthority('EXTERNAL_AUDIT_INVITE')";

    private final ClientLinkService firm;
    private final BusinessLinkService business;
    private final ClientSharedService shared;
    private final BusinessInviteService invites;
    private final FeatureGuard featureGuard;

    private TenantId firmTenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    // ---- the firm's side ----

    @GetMapping("/clients/{id}/links") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<ClientLinkService.Link>>> links(@PathVariable UUID id) { return ok(firm.links(firmTenant(), id)); }

    @PostMapping("/clients/{id}/links") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ClientLinkService.Invite>> invite(@PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Code created", firm.invite(firmTenant(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/clients/{id}/links/redeem/lookup") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<BusinessInviteService.Offer>> redeemLookup(@PathVariable UUID id, @RequestBody CodeBody b) { return ok(invites.lookup(firmTenant(), id, b.code())); }

    @PostMapping("/clients/{id}/links/redeem") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<ClientLinkService.Link>>> redeem(@PathVariable UUID id, @RequestBody CodeBody b) {
        TenantId t = firmTenant();
        invites.redeem(t, id, b.code(), TenantContext.getCurrentUserId());
        return ok(firm.links(t, id));
    }

    @PostMapping("/clients/{id}/links/{lid}/cancel") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<ClientLinkService.Link>>> cancel(@PathVariable UUID id, @PathVariable UUID lid) { return ok(firm.cancel(firmTenant(), id, lid, TenantContext.getCurrentUserId())); }

    @PostMapping("/clients/{id}/links/{lid}/end") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<ClientLinkService.Link>>> end(@PathVariable UUID id, @PathVariable UUID lid, @RequestBody ReasonBody b) { return ok(firm.end(firmTenant(), id, lid, b.reason(), TenantContext.getCurrentUserId())); }

    @GetMapping("/clients/{id}/shared") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<ClientSharedService.Shared>> shared(@PathVariable UUID id) { return ok(shared.read(firmTenant(), id, TenantContext.getCurrentUserId())); }

    // ---- the business's side (the business need not hold the audit-firm permissions, only the permission to manage its auditors) ----

    @GetMapping("/business/firm-links") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<List<BusinessLinkService.Row>>> mine() { return ok(business.list(TenantContext.getTenantIdAsObject())); }

    @GetMapping("/business/firm-invites") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<List<BusinessInviteService.Invite>>> myInvites() { return ok(invites.list(TenantContext.getTenantIdAsObject())); }

    @PostMapping("/business/firm-invites") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<BusinessInviteService.Created>> startLink(@RequestBody BusinessInviteService.CreateBody b) {
        return ok(invites.create(TenantContext.getTenantIdAsObject(), b, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/business/firm-invites/{iid}/cancel") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<List<BusinessInviteService.Invite>>> cancelInvite(@PathVariable UUID iid) { return ok(invites.cancel(TenantContext.getTenantIdAsObject(), iid)); }

    @PostMapping("/business/firm-links/lookup") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<BusinessLinkService.Pending>> lookup(@RequestBody CodeBody b) { return ok(business.lookup(TenantContext.getTenantIdAsObject(), b.code())); }

    @PostMapping("/business/firm-links/accept") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<List<BusinessLinkService.Row>>> accept(@RequestBody BusinessLinkService.AcceptBody b) { return ok(business.accept(TenantContext.getTenantIdAsObject(), b, TenantContext.getCurrentUserId())); }

    @PostMapping("/business/firm-links/{lid}/end") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<List<BusinessLinkService.Row>>> endMine(@PathVariable UUID lid, @RequestBody ReasonBody b) { return ok(business.end(TenantContext.getTenantIdAsObject(), lid, b.reason(), TenantContext.getCurrentUserId())); }
}
