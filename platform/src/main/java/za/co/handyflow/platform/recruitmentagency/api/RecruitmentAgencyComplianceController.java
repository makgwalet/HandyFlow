package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyComplianceService;
import za.co.handyflow.platform.recruitmentagency.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Client agreements, candidate consent, and the agency's submission settings. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency compliance", description = "Agreements, consent and submission settings")
public class RecruitmentAgencyComplianceController {

    private final RecruitmentAgencyComplianceService service;
    private final FeatureGuard featureGuard;

    // ── Agreements ───────────────────────────────────────────────────────────

    @GetMapping("/clients/{clientId}/agreements")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<AgreementResponse>>> listAgreements(@PathVariable UUID clientId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.listAgreements(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/agreements")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<AgreementResponse>> createAgreement(@PathVariable UUID clientId, @Valid @RequestBody AgreementRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Agreement saved",
                service.createAgreement(TenantContext.getTenantIdAsObject(), clientId, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/agreements/{id}")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<AgreementResponse>> updateAgreement(@PathVariable UUID id, @Valid @RequestBody AgreementRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Agreement updated",
                service.updateAgreement(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/agreements/{id}/activate")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<AgreementResponse>> activateAgreement(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Agreement activated",
                service.activateAgreement(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/agreements/{id}/terminate")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<AgreementResponse>> terminateAgreement(@PathVariable UUID id, @Valid @RequestBody TerminateAgreementRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Agreement terminated",
                service.terminateAgreement(TenantContext.getTenantIdAsObject(), id, req.reason())));
    }

    // ── Candidate consent ────────────────────────────────────────────────────

    @GetMapping("/consent-statement")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ConsentStatementResponse>> consentStatement() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.consentStatement()));
    }

    @GetMapping("/candidates/{candidateId}/consents")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_CANDIDATE_READ','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<ConsentResponse>>> listConsents(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.listConsents(TenantContext.getTenantIdAsObject(), candidateId)));
    }

    @PostMapping("/candidates/{candidateId}/consents")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ConsentResponse>> recordConsent(@PathVariable UUID candidateId, @Valid @RequestBody RecordConsentRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Consent recorded",
                service.recordConsent(TenantContext.getTenantIdAsObject(), candidateId, req,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/consents/{id}/withdraw")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ConsentResponse>> withdrawConsent(@PathVariable UUID id, @Valid @RequestBody WithdrawConsentRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Consent withdrawn",
                service.withdrawConsent(TenantContext.getTenantIdAsObject(), id, req.reason(), TenantContext.getCurrentUserId())));
    }

    // ── Settings ─────────────────────────────────────────────────────────────

    @PutMapping("/profile/submission-rules")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<SubmissionRulesRequest>> updateSubmissionRules(@RequestBody SubmissionRulesRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Submission settings saved",
                service.updateSubmissionRules(TenantContext.getTenantIdAsObject(), req)));
    }
}
