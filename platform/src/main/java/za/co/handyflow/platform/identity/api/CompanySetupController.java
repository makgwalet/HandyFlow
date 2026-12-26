package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.identity.application.internal.GrantCeiling;
import za.co.handyflow.platform.identity.dto.request.RegistrationRequest;
import za.co.handyflow.platform.identity.onboarding.Checklist;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@RestController
@RequestMapping("/api/v1/onboarding")
@RequiredArgsConstructor
@Tag(name = "Onboarding", description = "Signing up, and the setup checklist")
public class CompanySetupController {

    public record StepBody(@NotBlank String item, @NotNull Checklist.State state) {}

    private final Registration registration;
    private final Checklist checklist;
    private final SessionCookies cookies;

    @GetMapping("/options")
    @Operation(summary = "What the sign-up page offers: kinds of business, sizes, documents and channels. Public, the same for everyone")
    public ResponseEntity<ApiResponse<Registration.Options>> options() { return ResponseEntity.ok(ApiResponse.success(registration.options())); }

    @PostMapping("/registrations")
    @Operation(summary = "Create a company with its owner, and sign the owner in. Public, 5 an hour")
    public ResponseEntity<ApiResponse<Registration.Registered>> register(@Valid @RequestBody RegistrationRequest body, HttpServletRequest request, HttpServletResponse response) {
        Registration.Registered done = registration.register(body, SessionCookies.ip(request));
        cookies.start(done.session(), request, response);
        return ResponseEntity.status(HttpStatus.CREATED).header("Cache-Control", "no-store").body(ApiResponse.success("Registration successful", done));
    }

    @GetMapping("/checklist")
    @PreAuthorize("hasAuthority('ONBOARDING_MANAGE')")
    @Operation(summary = "The setup checklist of the company. Empty for a company from before there was one")
    public ResponseEntity<ApiResponse<Checklist.View>> checklist() {
        return ResponseEntity.ok(ApiResponse.success(checklist.of(TenantContext.getTenantIdAsObject().getValue(), TenantContext.getCurrentUserId(), GrantCeiling.callerAuthorities())));
    }

    @PatchMapping("/checklist")
    @PreAuthorize("hasAuthority('ONBOARDING_MANAGE')")
    @Operation(summary = "Tick, skip or reopen one step")
    public ResponseEntity<ApiResponse<Checklist.View>> step(@Valid @RequestBody StepBody body) {
        return ResponseEntity.ok(ApiResponse.success(checklist.set(TenantContext.getTenantIdAsObject().getValue(), TenantContext.getCurrentUserId(), GrantCeiling.callerAuthorities(), body.item(), body.state())));
    }
}
