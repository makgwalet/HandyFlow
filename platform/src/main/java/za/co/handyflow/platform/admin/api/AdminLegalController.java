package za.co.handyflow.platform.admin.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.admin.domain.model.AdminAuditLog;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.LegalPublishing;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** HandyFlow's own terms and privacy policy. Publishing is final: a version is never changed, because people accepted its words. */
@RestController
@RequestMapping("/api/v1/admin/legal/documents")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ADMIN_LEGAL_PUBLISH')")
@Tag(name = "Admin Portal - Legal documents")
public class AdminLegalController {

    public record PublishBody(@NotBlank String type, @NotBlank String title, @NotBlank String body) {}

    private final LegalPublishing legal;
    private final AdminAuditLogRepository audit;

    @GetMapping
    @Operation(summary = "Every version, newest first, with how many people accepted it")
    public ResponseEntity<ApiResponse<List<LegalPublishing.Version>>> versions() { return ResponseEntity.ok(ApiResponse.success(legal.versions())); }

    @PostMapping
    @Operation(summary = "Publish the next version at once. Everyone is asked to accept it the next time they open HandyFlow")
    public ResponseEntity<ApiResponse<LegalPublishing.Version>> publish(@Valid @RequestBody PublishBody b, Authentication auth, HttpServletRequest http) {
        UUID admin = UUID.fromString(auth.getPrincipal().toString());
        LegalPublishing.Version v = legal.publish(b.type(), b.title(), b.body(), admin);
        String email = auth.getDetails() instanceof Map<?, ?> d && d.get("email") instanceof String e ? e : "unknown-admin";
        audit.save(AdminAuditLog.create(admin, email, "PUBLISH_LEGAL_DOCUMENT", "LEGAL_DOCUMENT", v.type() + " " + v.version(), v.title(), null, http.getRemoteAddr()));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Published", v));
    }
}
