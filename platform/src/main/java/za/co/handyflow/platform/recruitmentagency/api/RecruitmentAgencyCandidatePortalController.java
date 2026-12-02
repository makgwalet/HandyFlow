package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyCandidatePortalService;
import za.co.handyflow.platform.recruitmentagency.dto.CandidatePortalDtos.*;
import za.co.handyflow.platform.recruitmentagency.dto.ConsentResponse;
import za.co.handyflow.platform.recruitmentagency.dto.ConsentStatementResponse;
import za.co.handyflow.platform.recruitmentagency.dto.PortalAuthResponse;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.UUID;

/**
 * The candidate's own portal. Sign-up sits under /portal/auth/** (already public and rate limited); everything else needs a portal login
 * and works only on the signed-in person's own grant. Sign in with the existing POST /portal/auth/login.
 */
@RestController
@RequestMapping("/api/v1/recruitment-agency/portal")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency Candidate Portal", description = "Candidate self-service")
public class RecruitmentAgencyCandidatePortalController {

    private final RecruitmentAgencyCandidatePortalService service;

    @PostMapping("/auth/candidate/register")
    public ResponseEntity<ApiResponse<PortalAuthResponse>> register(@Valid @RequestBody CandidateRegisterRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Account created", service.register(req)));
    }

    @PostMapping("/candidate/accept-invite")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<AgencyLink>> accept(@Valid @RequestBody AcceptInviteRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.acceptWhileSignedIn(me(), req.inviteToken())));
    }

    @GetMapping("/candidate/agencies")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<List<AgencyLink>>> agencies() {
        return ResponseEntity.ok(ApiResponse.success(service.myAgencies(me())));
    }

    @GetMapping("/candidate/{grantId}/profile")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<MyProfile>> profile(@PathVariable UUID grantId) {
        return ResponseEntity.ok(ApiResponse.success(service.profile(me(), grantId)));
    }

    @PutMapping("/candidate/{grantId}/profile")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<MyProfile>> updateProfile(@PathVariable UUID grantId, @Valid @RequestBody UpdateMyProfileRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Details saved", service.updateProfile(me(), grantId, req)));
    }

    @GetMapping("/candidate/consent-statement")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<ConsentStatementResponse>> statement() {
        return ResponseEntity.ok(ApiResponse.success(service.statement()));
    }

    @GetMapping("/candidate/{grantId}/consents")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<List<ConsentResponse>>> consents(@PathVariable UUID grantId) {
        return ResponseEntity.ok(ApiResponse.success(service.consents(me(), grantId)));
    }

    @PostMapping("/candidate/{grantId}/consents")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<ConsentResponse>> give(@PathVariable UUID grantId, @Valid @RequestBody GiveConsentRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Thank you, your agreement is recorded", service.giveConsent(me(), grantId, req.purpose())));
    }

    @PostMapping("/candidate/{grantId}/consents/{consentId}/withdraw")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<ConsentResponse>> withdraw(@PathVariable UUID grantId, @PathVariable UUID consentId,
                                                                 @Valid @RequestBody WithdrawMyConsentRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Your agreement is withdrawn", service.withdrawConsent(me(), grantId, consentId, req.reason())));
    }

    @GetMapping("/candidate/{grantId}/applications")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<List<MyApplication>>> applications(@PathVariable UUID grantId) {
        return ResponseEntity.ok(ApiResponse.success(service.applications(me(), grantId)));
    }

    @GetMapping("/candidate/{grantId}/roles")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<List<OpenRole>>> roles(@PathVariable UUID grantId) {
        return ResponseEntity.ok(ApiResponse.success(service.openRoles(me(), grantId)));
    }

    @PostMapping("/candidate/{grantId}/roles/{requisitionId}/apply")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<MyApplication>> apply(@PathVariable UUID grantId, @PathVariable UUID requisitionId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Your application is in", service.apply(me(), grantId, requisitionId)));
    }

    @PostMapping("/candidate/{grantId}/applications/{applicationId}/withdraw")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<MyApplication>> withdrawApplication(@PathVariable UUID grantId, @PathVariable UUID applicationId,
                                                                          @Valid @RequestBody WithdrawApplicationRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Application withdrawn", service.withdrawApplication(me(), grantId, applicationId, req.reason())));
    }

    @GetMapping("/candidate/{grantId}/my-data")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<MyDataExport>> myData(@PathVariable UUID grantId) {
        return ResponseEntity.ok(ApiResponse.success(service.export(me(), grantId)));
    }

    private static UUID me() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
