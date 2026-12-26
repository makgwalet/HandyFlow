package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.identity.application.internal.AuthService;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.mfa.MfaService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.RefreshCookieUtil;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/** Signing in on the web, in one step or more. POST /auth/login stays for older callers. */
@RestController
@RequestMapping("/api/v1/auth/sessions")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Sign in with an email address, a password and, where it is on, a code")
public class SessionController {

    public enum Next { SIGNED_IN, CHOOSE_COMPANY, MFA_REQUIRED, MFA_SETUP_REQUIRED }

    /** @param challengeId goes back with the code; it opens nothing by itself @param companies to choose from, then send the same again with companySlug */
    public record SignInAnswer(Next next, AuthResponse session, String challengeId, List<AuthService.Company> companies) {}

    public record SignInBody(@NotBlank(message = "Email is required") @Email(message = "Invalid email format") String email, @NotBlank(message = "Password is required") String password, String companySlug) {}

    public record ChallengeBody(@NotBlank String challengeId) {}

    public record CodeBody(@NotBlank String challengeId, @NotBlank(message = "Enter the code") @Size(max = 20) String code) {}

    private final AuthService auth;
    private final SessionCookies cookies;

    @PostMapping
    @Operation(summary = "Sign in. The company is only needed when the address and password fit more than one")
    public ResponseEntity<ApiResponse<SignInAnswer>> signIn(@Valid @RequestBody SignInBody body, HttpServletRequest request, HttpServletResponse response) {
        AuthService.SignIn s = auth.signIn(body.email(), body.password(), body.companySlug());
        if (s.session() != null) cookies.start(s.session(), request, response);
        return ok(answer(s));
    }

    private static SignInAnswer answer(AuthService.SignIn s) {
        Next next = s.session() != null ? Next.SIGNED_IN : s.needs() == MfaService.Kind.CODE ? Next.MFA_REQUIRED : s.needs() == MfaService.Kind.SETUP ? Next.MFA_SETUP_REQUIRED : Next.CHOOSE_COMPANY;
        return new SignInAnswer(next, s.session(), s.challenge(), s.companies());
    }

    public record SwitchBody(@jakarta.validation.constraints.NotNull(message = "Choose a company") java.util.UUID membershipId) {}

    @PostMapping("/switch")
    @org.springframework.security.access.prepost.PreAuthorize("isAuthenticated()")
    @Operation(summary = "Open another of my companies without the password. The session of the company I leave ends in this browser")
    public ResponseEntity<ApiResponse<SignInAnswer>> change(@Valid @RequestBody SwitchBody body, @org.springframework.web.bind.annotation.CookieValue(name = RefreshCookieUtil.COOKIE_NAME, required = false) String old, HttpServletRequest request, HttpServletResponse response) {
        AuthService.SignIn s = auth.switchTo(TenantContext.getCurrentUserId(), body.membershipId());
        if (s.session() != null) cookies.replace(old, s.session(), request, response);
        return ok(answer(s));
    }

    @PostMapping("/mfa")
    @Operation(summary = "The code of the authenticator app, or a recovery code")
    public ResponseEntity<ApiResponse<AuthResponse>> code(@Valid @RequestBody CodeBody body, @org.springframework.web.bind.annotation.CookieValue(name = RefreshCookieUtil.COOKIE_NAME, required = false) String old, HttpServletRequest request, HttpServletResponse response) {
        AuthResponse session = auth.signInWithCode(body.challengeId(), body.code());
        cookies.replace(old, session, request, response);
        return ok(session);
    }

    @PostMapping("/mfa/setup")
    @Operation(summary = "Someone whose role needs two-step sign-in: the secret for the authenticator app")
    public ResponseEntity<ApiResponse<MfaService.Setup>> setup(@Valid @RequestBody ChallengeBody body) { return ok(auth.beginSetup(body.challengeId())); }

    @PostMapping("/mfa/confirm")
    @Operation(summary = "Proves that the app works; answers with the session and the recovery codes, which are shown once")
    public ResponseEntity<ApiResponse<AuthService.SetUp>> confirm(@Valid @RequestBody CodeBody body, @org.springframework.web.bind.annotation.CookieValue(name = RefreshCookieUtil.COOKIE_NAME, required = false) String old, HttpServletRequest request, HttpServletResponse response) {
        AuthService.SetUp done = auth.confirmSetup(body.challengeId(), body.code());
        cookies.replace(old, done.session(), request, response);
        return ok(done);
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(data)); }
}
