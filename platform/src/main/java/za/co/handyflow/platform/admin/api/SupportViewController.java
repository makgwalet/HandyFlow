package za.co.handyflow.platform.admin.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.admin.application.internal.SupportSessions;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.JwtService;

import java.util.UUID;

/** The web app's side of a support session. Public like signing in: the one-time code, or the session's own token, is the proof. */
@RestController
@RequestMapping("/api/v1/auth/support-view")
@RequiredArgsConstructor
@Tag(name = "Support view")
public class SupportViewController {

    public record Code(String code) {}
    public record Token(String token) {}

    private final SupportSessions sessions;
    private final JwtService tokens;

    @PostMapping
    @Operation(summary = "Exchange the one-time code from the admin console for a read-only token of this one company")
    public ResponseEntity<ApiResponse<SupportSessions.View>> open(@RequestBody Code body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(sessions.exchange(body.code())));
    }

    @PostMapping("/end")
    @Operation(summary = "End the session from its banner")
    public ResponseEntity<ApiResponse<Void>> end(@RequestBody Token body) {
        if (body.token() != null && tokens.isTokenValid(body.token()) && tokens.isImpersonation(body.token()))
            sessions.end(UUID.fromString(tokens.extractAllClaims(body.token()).get("sessionId", String.class)), "the banner in the web app");
        return ResponseEntity.ok(ApiResponse.success("Ended", null));
    }
}
