package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerPortalService;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerPortalService.*;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerService.StatementRow;
import za.co.handyflow.platform.property.dto.PortalAuthResponse;
import za.co.handyflow.platform.property.dto.PortalRegisterRequest;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.UUID;

/**
 * The owner portal (PR-21). The path contains "/portal/" so the portal sign-in filter runs on it. Every call is checked against a live grant
 * on the owner. View and download only.
 */
@RestController
@RequestMapping("/api/v1/property/portal")
@RequiredArgsConstructor
@Tag(name = "Property Owner Portal")
public class PropOwnerPortalController {

    private final PropertyOwnerPortalService service;

    public record AcceptRequest(String token) {}

    private static UUID user() { return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString()); }

    /** Public: a new owner sets a password with the invite token. */
    @PostMapping("/auth/owner-register")
    public ResponseEntity<ApiResponse<PortalAuthResponse>> register(@Valid @RequestBody PortalRegisterRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Account created", service.registerViaInvite(req.inviteToken(), req.password(), req.fullName())));
    }

    @PostMapping("/owner/accept")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<Void>> accept(@RequestBody AcceptRequest req) {
        service.acceptExisting(user(), req.token());
        return ResponseEntity.ok(ApiResponse.success("Access added", null));
    }

    @GetMapping("/owner/mine")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<List<OwnerRef>>> mine() { return ResponseEntity.ok(ApiResponse.success(service.mine(user()))); }

    @GetMapping("/owner/{ownerId}/summary")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<Summary>> summary(@PathVariable UUID ownerId) { return ResponseEntity.ok(ApiResponse.success(service.summary(user(), ownerId))); }

    @GetMapping("/owner/{ownerId}/statements")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<List<StatementRow>>> statements(@PathVariable UUID ownerId) { return ResponseEntity.ok(ApiResponse.success(service.statements(user(), ownerId))); }

    @GetMapping(value = "/owner/{ownerId}/statements/{id}/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<byte[]> statementPdf(@PathVariable UUID ownerId, @PathVariable UUID id) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Owner statement.pdf\"").header("Cache-Control", "no-store")
                .contentType(MediaType.APPLICATION_PDF).body(service.statementPdf(user(), ownerId, id));
    }

    @GetMapping("/owner/{ownerId}/leases")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<List<LeaseDocRow>>> leases(@PathVariable UUID ownerId) { return ResponseEntity.ok(ApiResponse.success(service.signedLeases(user(), ownerId))); }

    @GetMapping(value = "/owner/{ownerId}/leases/{leaseId}/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<byte[]> leasePdf(@PathVariable UUID ownerId, @PathVariable UUID leaseId) {
        return PropertyLeaseSigningController.pdf(service.signedLeasePdf(user(), ownerId, leaseId), "Signed lease.pdf");
    }
}
