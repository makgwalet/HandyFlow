package za.co.handyflow.platform.property.api;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.property.application.internal.PropPortalDataService;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseSigningService;

import java.util.UUID;

/** The tenant downloads their own signed lease from the portal (PR-16). Access is checked the same way as the rest of the portal. */
@RestController
@RequestMapping("/api/v1/property/portal")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PORTAL_USER')")
public class PropPortalLeaseDocController {

    private final PropPortalDataService portalData;
    private final PropertyLeaseSigningService signing;

    @GetMapping(value = "/leases/{leaseId}/signed-lease", produces = "application/pdf")
    public ResponseEntity<byte[]> signedLease(@PathVariable UUID leaseId) {
        UUID user = UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
        portalData.getMyLease(user, leaseId);   // throws unless this portal user has an active grant on the lease
        return PropertyLeaseSigningController.pdf(signing.executedPdfForPortal(leaseId), "Signed lease.pdf");
    }
}
