package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokClientPortalService;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.Map;

/**
 * The client's page. Public (no sign-in): the private link's secret in the address is the credential and is re-checked on every call. Read only, one client,
 * never cached. Its path must be on the public list in SecurityConfig and rate limited in RateLimitFilter (PublicPathsPinnedTest checks both).
 */
@RestController
@RequestMapping("/api/public/brokerage-client/{token}")
@RequiredArgsConstructor
@Tag(name = "Insurance Brokerage - Client portal", description = "Private client link, read only")
public class InsBrokClientPortalController {

    private final InsBrokClientPortalService portal;

    @GetMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> overview(@PathVariable String token, HttpServletRequest req) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff")
                .body(ApiResponse.success(portal.overview(portal.resolve(token, req.getRemoteAddr()))));
    }

    @GetMapping("/documents/{docId}")
    public ResponseEntity<byte[]> document(@PathVariable String token, @PathVariable java.util.UUID docId, HttpServletRequest req) {
        return InsBrokPolicyDocumentController.file(portal.download(portal.resolve(token, req.getRemoteAddr()), docId));
    }
}
