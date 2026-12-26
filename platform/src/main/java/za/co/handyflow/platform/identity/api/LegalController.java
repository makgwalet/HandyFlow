package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/legal")
@RequiredArgsConstructor
@Tag(name = "Legal documents", description = "HandyFlow's terms and privacy policy, and who accepted which version")
public class LegalController {

    public record AcceptBody(@NotEmpty List<UUID> documentIds) {}

    private final LegalDocuments legal;

    @GetMapping("/documents")
    @Operation(summary = "The current version of each document. Public")
    public ResponseEntity<ApiResponse<List<LegalDocuments.Document>>> documents() { return ResponseEntity.ok(ApiResponse.success(legal.current())); }

    @PostMapping("/acceptances")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Accept the current version for yourself. Version and time are kept")
    public ResponseEntity<ApiResponse<List<LegalDocuments.Document>>> accept(@Valid @RequestBody AcceptBody body, HttpServletRequest request) {
        UUID me = TenantContext.getCurrentUserId();
        legal.accept(TenantContext.getTenantIdAsObject().getValue(), me, body.documentIds(), LegalDocuments.Source.PROMPT, SessionCookies.ip(request));
        return ResponseEntity.ok(ApiResponse.success("Accepted", legal.pending(me)));
    }
}
