package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.property.application.internal.LeaseLifecycleService;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseSigningService;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseSigningService.SignView;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseSigningService.Submitted;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Map;

/**
 * The page a landlord or tenant opens from their emailed link (PR-16). No sign-in: the link's random token is the key and only its hash is stored.
 * It sits under /api/v1/sign/, which is already open to the public and rate limited, next to the contract signing endpoints.
 */
@RestController
@RequestMapping("/api/v1/sign/property/{token}")
@RequiredArgsConstructor
@Tag(name = "Property lease signing (public link)")
public class PropertyLeaseSignPublicController {

    private final PropertyLeaseSigningService service;
    private final LeaseLifecycleService lifecycle;

    public record OtpRequest() {}
    public record SubmitRequest(String otp, String signature, String typedName, boolean agreed) {}

    @GetMapping
    public ResponseEntity<ApiResponse<SignView>> open(@PathVariable String token, HttpServletRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.open(token, req.getRemoteAddr(), req.getHeader("User-Agent"))));
    }

    @GetMapping(value = "/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable String token) {
        return PropertyLeaseSigningController.pdf(service.pdfFor(token), "Lease.pdf");
    }

    @PostMapping("/otp")
    public ResponseEntity<ApiResponse<Map<String, String>>> otp(@PathVariable String token, HttpServletRequest req) {
        String masked = service.requestOtp(token, req.getRemoteAddr(), req.getHeader("User-Agent"));
        return ResponseEntity.ok(ApiResponse.success(Map.of("phone", masked == null ? "" : masked)));
    }

    @PostMapping("/submit")
    public ResponseEntity<ApiResponse<Map<String, Object>>> submit(@PathVariable String token, @RequestBody SubmitRequest body, HttpServletRequest req) {
        Submitted done = service.submit(token, body.otp(), body.signature(), body.typedName(), body.agreed(), req.getRemoteAddr(), req.getHeader("User-Agent"));
        if (done.allSigned()) {
            // The signatures are already saved. Starting the lease is a separate step that can never undo them; the nightly job retries it.
            try { lifecycle.afterSigned(TenantId.of(done.tenantId()), done.leaseId()); }
            catch (Exception e) { org.slf4j.LoggerFactory.getLogger(getClass()).error("[Property] lease {} signed but the lifecycle step failed: {}", done.leaseId(), e.getMessage(), e); }
        }
        return ResponseEntity.ok(ApiResponse.success(Map.of("signed", true, "allSigned", done.allSigned())));
    }
}
