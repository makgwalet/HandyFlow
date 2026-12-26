package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.identity.application.internal.AccountSecurity;
import za.co.handyflow.platform.identity.accounts.Accounts;
import za.co.handyflow.platform.identity.mfa.MfaService;
import za.co.handyflow.platform.identity.onboarding.MarketingConsents;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a person arranges for themselves. Everything is about the person in the token; only the reset names someone else and needs a right. */
@RestController
@RequestMapping("/api/v1/identity")
@RequiredArgsConstructor
@Tag(name = "My account", description = "Email address, two-step sign-in and news from HandyFlow")
public class MyAccountController {

    public record PasswordBody(@NotBlank(message = "Enter your password") String password, @Size(max = 20) String code) {}

    public record CodeBody(@NotBlank(message = "Enter the code") @Size(max = 20) String code) {}

    private final AccountSecurity security;
    private final MarketingConsents marketing;

    @GetMapping("/me/attention")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "What still waits for me: my address, two-step sign-in, documents to accept")
    public ResponseEntity<ApiResponse<AccountSecurity.Attention>> attention() { return ok(security.attention(tenant(), me())); }

    @PostMapping("/me/verification-email")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Send me a new link to confirm my address")
    public ResponseEntity<ApiResponse<Void>> verification() { security.sendVerification(tenant(), me()); return ok(null); }

    @GetMapping("/me/marketing-consents")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Whether HandyFlow may send me news, by channel")
    public ResponseEntity<ApiResponse<List<MarketingConsents.Consent>>> consents() { return ok(marketing.of(me())); }

    @PutMapping("/me/marketing-consents")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Give or take back consent for one or more channels")
    public ResponseEntity<ApiResponse<List<MarketingConsents.Consent>>> consents(@NotNull @RequestBody Map<String, Boolean> answers) {
        marketing.record(tenant().getValue(), me(), answers, MarketingConsents.Source.PROFILE);
        return ok(marketing.of(me()));
    }

    @PostMapping("/me/two-step/setup")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "A secret for my authenticator app. Send a code as well to move to another phone")
    public ResponseEntity<ApiResponse<MfaService.Setup>> setup(@Valid @RequestBody PasswordBody b) { return ok(security.beginTwoStep(tenant(), me(), b.password(), b.code())); }

    @PostMapping("/me/two-step/confirm")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Switch it on with the first code. Answers with the recovery codes, which are shown once")
    public ResponseEntity<ApiResponse<List<String>>> confirm(@Valid @RequestBody CodeBody b) { return ok(security.confirmTwoStep(tenant(), me(), b.code())); }

    @PostMapping("/me/two-step/recovery-codes")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "New recovery codes; the old ones stop working")
    public ResponseEntity<ApiResponse<List<String>>> codes(@Valid @RequestBody PasswordBody b) { return ok(security.newRecoveryCodes(tenant(), me(), b.password(), b.code())); }

    @PostMapping("/me/two-step/off")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Turn it off. Refused when my role needs it")
    public ResponseEntity<ApiResponse<Void>> off(@Valid @RequestBody PasswordBody b) { security.turnOffTwoStep(tenant(), me(), b.password(), b.code()); return ok(null); }

    public record LinkBody(@NotBlank(message = "Enter the password") String password) {}

    @GetMapping("/me/companies")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "The companies I work for: linked ones, and ones with my confirmed address that I can link")
    public ResponseEntity<ApiResponse<List<Accounts.Company>>> companies() { return ok(security.companies(tenant(), me())); }

    @PostMapping("/me/companies/{membershipId}/link")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Link a company with the password I use there. After that one password opens both")
    public ResponseEntity<ApiResponse<List<Accounts.Company>>> link(@PathVariable UUID membershipId, @Valid @RequestBody LinkBody b) { return ok(security.linkCompany(tenant(), me(), membershipId, b.password())); }

    @PostMapping("/me/companies/{membershipId}/unlink")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Take a company out of my account again. Needs my password")
    public ResponseEntity<ApiResponse<List<Accounts.Company>>> unlink(@PathVariable UUID membershipId, @Valid @RequestBody LinkBody b) { return ok(security.unlinkCompany(tenant(), me(), membershipId, b.password())); }

    @PostMapping("/users/{id}/two-step/reset")
    @PreAuthorize("hasAuthority('USER_UPDATE')")
    @Operation(summary = "Someone lost their phone and their recovery codes: forget both, and sign them out everywhere")
    public ResponseEntity<ApiResponse<Void>> reset(@PathVariable UUID id) { security.resetTwoStep(tenant(), me(), id); return ok(null); }

    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }

    private static UUID me() { return TenantContext.getCurrentUserId(); }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(data)); }
}
