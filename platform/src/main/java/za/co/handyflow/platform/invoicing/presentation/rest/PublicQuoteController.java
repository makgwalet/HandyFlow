package za.co.handyflow.platform.invoicing.presentation.rest;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.QuotePublicAccessService;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.UUID;

/**
 * PUBLIC, UNAUTHENTICATED routes — reachable by anyone holding a valid
 * quote token (sent only via email to the client).
 *
 * WHY /api/v1/portal/quotes and not a new prefix?
 * SecurityConfig already permitAll's "/api/v1/portal/**" (used elsewhere
 * for other client-facing, no-login flows). Nesting here means this
 * feature needs ZERO changes to SecurityConfig — it inherits a path
 * already proven to pass through the custom JWT filter chain correctly,
 * rather than introducing a new permitAll rule that would need separate
 * verification against those filters.
 *
 * Do NOT add @PreAuthorize here or route through tenant-scoped
 * infrastructure (TenantContext etc.) — there is no authenticated
 * principal on these requests. The token itself is the only credential.
 */
@RestController
@RequestMapping("/api/v1/portal/quotes")
@RequiredArgsConstructor
public class PublicQuoteController {

    private final QuotePublicAccessService publicAccessService;

    @GetMapping("/{token}")
    public ResponseEntity<ApiResponse<?>> view(@PathVariable UUID token) {
        return ResponseEntity.ok(ApiResponse.success("Quote", publicAccessService.getByToken(token)));
    }

    /** The client types their name; that is the acceptance. */
    public record AcceptRequest(String name) {}

    /** Why the client is declining; optional. */
    public record RejectRequest(String reason) {}

    @PostMapping("/{token}/accept")
    public ResponseEntity<ApiResponse<?>> accept(@PathVariable UUID token, @RequestBody AcceptRequest body) {
        return ResponseEntity.ok(ApiResponse.success("Quote accepted", publicAccessService.acceptByToken(token, body.name())));
    }

    @PostMapping("/{token}/reject")
    public ResponseEntity<ApiResponse<?>> reject(@PathVariable UUID token, @RequestBody(required = false) RejectRequest body) {
        return ResponseEntity.ok(ApiResponse.success("Quote declined",
                publicAccessService.rejectByToken(token, body == null ? null : body.reason())));
    }

    @GetMapping("/{token}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID token) {
        var file = publicAccessService.pdfByToken(token);
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + file.filename().replaceAll("[^A-Za-z0-9._-]", "_") + "\"")
                .contentType(org.springframework.http.MediaType.APPLICATION_PDF)
                .body(file.bytes());
    }
}