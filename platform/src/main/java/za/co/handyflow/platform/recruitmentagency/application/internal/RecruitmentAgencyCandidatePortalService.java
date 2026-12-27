package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.CandidatePortalDtos.*;
import za.co.handyflow.platform.recruitmentagency.dto.ConsentResponse;
import za.co.handyflow.platform.recruitmentagency.dto.ConsentStatementResponse;
import za.co.handyflow.platform.recruitmentagency.dto.PortalAuthResponse;
import za.co.handyflow.platform.recruitmentagency.dto.RecordConsentRequest;
import za.co.handyflow.platform.shared.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The candidate portal: the agency invites a candidate; the candidate signs in and sees their own details, decides what they agree to,
 * and follows their applications. Every portal call is tied to one ACTIVE grant belonging to the signed-in person, so a candidate can
 * only ever reach their own record at their own agency.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyCandidatePortalService {

    private final RecCandidatePortalGrantRepository grantRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyProfileRepository profileRepo;
    private final RecAgencyApplicationRepository applicationRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyCandidateConsentRepository consentRepo;
    private final RecruitmentAgencyComplianceService complianceService;
    private final PortalUserRepository portalUserRepo;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService portalJwtService;
    private final EmailService emailService;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    // ── Agency side ──────────────────────────────────────────────────────────

    @Transactional
    public CandidateAccessResponse invite(TenantId tenantId, UUID candidateId, UUID invitedBy) {
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenantId.getValue(), candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));
        boolean live = grantRepo.findForCandidate(tenantId.getValue(), candidateId).stream()
                .anyMatch(g -> "PENDING".equals(g.getStatus()) || "ACTIVE".equals(g.getStatus()));
        RecCandidatePortalRules.checkCanInvite(candidate.getStatus(), candidate.getEmail(), live);

        RecCandidatePortalGrant grant = RecCandidatePortalGrant.createInvite(tenantId.getValue(), candidateId, candidate.getEmail(), invitedBy);
        grantRepo.save(grant);
        String agency = agencyName(tenantId.getValue());
        emailService.send(grant.getInviteEmail(), agency + " has invited you to their candidate portal",
                EmailTemplates.candidatePortalInvite(candidate.getFullName(), agency,
                        frontendUrl + "/recruitment-agency/candidate-portal/accept-invite?token=" + grant.getInviteToken()));
        log.info("Candidate portal invite sent candidate={} tenant={}", candidateId, tenantId.getValue());
        return toAccess(grant);
    }

    @Transactional(readOnly = true)
    public List<CandidateAccessResponse> listAccess(TenantId tenantId, UUID candidateId) {
        candidateRepo.findByTenantAndId(tenantId.getValue(), candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));
        return grantRepo.findForCandidate(tenantId.getValue(), candidateId).stream().map(this::toAccess).toList();
    }

    @Transactional
    public CandidateAccessResponse revoke(TenantId tenantId, UUID grantId, UUID by) {
        RecCandidatePortalGrant g = grantRepo.findByTenantAndId(tenantId.getValue(), grantId)
                .orElseThrow(() -> new ResourceNotFoundException("CandidatePortalAccess", grantId.toString()));
        if ("REVOKED".equals(g.getStatus())) {
            throw new HandyFlowException("This access has already been revoked", HttpStatus.CONFLICT, "ALREADY_REVOKED");
        }
        g.revoke(by);
        grantRepo.save(g);
        return toAccess(g);
    }

    // ── Sign-up ──────────────────────────────────────────────────────────────

    /** First-time sign-up with the invite link: creates the login. */
    @Transactional
    public PortalAuthResponse register(CandidateRegisterRequest req) {
        RecCandidatePortalGrant grant = validInvite(req.inviteToken());
        if (portalUserRepo.findByEmail(grant.getInviteEmail()).isPresent()) {
            throw new HandyFlowException("An account already exists for this email. Log in, then accept the invite.",
                    HttpStatus.CONFLICT, "ACCOUNT_EXISTS");
        }
        PortalUser user = PortalUser.create(grant.getInviteEmail(), passwordEncoder.encode(req.password()), req.fullName());
        portalUserRepo.save(user);
        grant.acceptInvite(user.getId());
        grantRepo.save(grant);
        log.info("Candidate portal account created grant={}", grant.getId());
        return new PortalAuthResponse(portalJwtService.generateToken(user.getId(), user.getEmail()), user.getId(), user.getEmail(), user.getFullName());
    }

    /** For someone who already has a portal login (for example as a client contact): links the invite to it. */
    @Transactional
    public AgencyLink acceptWhileSignedIn(UUID portalUserId, String inviteToken) {
        RecCandidatePortalGrant grant = validInvite(inviteToken);
        PortalUser user = portalUserRepo.findById(portalUserId)
                .orElseThrow(() -> new HandyFlowException("Account not found", HttpStatus.UNAUTHORIZED, "NO_ACCOUNT"));
        RecCandidatePortalRules.checkAcceptingEmail(grant.getInviteEmail(), user.getEmail());
        grant.acceptInvite(user.getId());
        grantRepo.save(grant);
        return new AgencyLink(grant.getId(), agencyName(grant.getTenantId()));
    }

    private RecCandidatePortalGrant validInvite(String token) {
        RecCandidatePortalGrant grant = grantRepo.findByInviteToken(token)
                .orElseThrow(() -> new HandyFlowException("This invite link is invalid", HttpStatus.BAD_REQUEST, "INVALID_INVITE"));
        if (!grant.isInviteValid()) {
            throw new HandyFlowException("This invite link has expired or has already been used", HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }
        return grant;
    }

    // ── Candidate side ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AgencyLink> myAgencies(UUID portalUserId) {
        return grantRepo.findActiveForUser(portalUserId).stream()
                .map(g -> new AgencyLink(g.getId(), agencyName(g.getTenantId()))).toList();
    }

    @Transactional(readOnly = true)
    public MyProfile profile(UUID portalUserId, UUID grantId) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        return toProfile(g, candidateOf(g));
    }

    @Transactional
    public MyProfile updateProfile(UUID portalUserId, UUID grantId, UpdateMyProfileRequest req) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        RecAgencyCandidate c = candidateOf(g);
        // Name, email and the agency's own notes are not the candidate's to change here; the email is the login.
        String notice = blankToNull(req.noticePeriod());
        String auth = blankToNull(req.workAuthorisation());
        RecAgencyCandidateProfileRules.validate(c.getStatus(), notice, auth, req.workPermitExpiresOn(), req.expectedSalary(),
                req.yearsExperience(), blankToNull(req.linkedinUrl()));
        RecCandidatePortalRules.checkOwnDetails(req.linkedinUrl(), req.expectedSalary(), req.province());
        c.updateProfile(c.getFullName(), c.getEmail(), req.phone(), req.currentTitle(), req.currentEmployer(), req.skills(), c.getNotes(),
                req.summary(), req.city(), RecCandidatePortalRules.canonicalProvince(req.province()), req.willingToRelocate(), notice, req.expectedSalary(), auth,
                req.workPermitExpiresOn(), req.highestQualification(), req.yearsExperience(), req.linkedinUrl());
        candidateRepo.save(c);
        return toProfile(g, c);
    }

    @Transactional(readOnly = true)
    public ConsentStatementResponse statement() {
        return complianceService.consentStatement();
    }

    @Transactional(readOnly = true)
    public List<ConsentResponse> consents(UUID portalUserId, UUID grantId) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        return complianceService.listConsents(TenantId.of(g.getTenantId()), g.getCandidateId());
    }

    @Transactional
    public ConsentResponse giveConsent(UUID portalUserId, UUID grantId, String purpose) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        PortalUser user = portalUserRepo.findById(portalUserId).orElseThrow();
        return complianceService.recordConsent(TenantId.of(g.getTenantId()), g.getCandidateId(),
                new RecordConsentRequest(purpose, "ONLINE", LocalDate.now(), null, "Candidate portal"), portalUserId, user.getFullName());
    }

    @Transactional
    public ConsentResponse withdrawConsent(UUID portalUserId, UUID grantId, UUID consentId, String reason) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        // Only the candidate's own consent records, never another person's.
        boolean theirs = consentRepo.findForCandidate(g.getTenantId(), g.getCandidateId()).stream().anyMatch(c -> c.getId().equals(consentId));
        if (!theirs) throw new ResourceNotFoundException("Consent", consentId.toString());
        return complianceService.withdrawConsent(TenantId.of(g.getTenantId()), consentId,
                reason == null || reason.isBlank() ? "Withdrawn by the candidate in the portal" : reason.trim(), portalUserId);
    }

    @Transactional(readOnly = true)
    public List<MyApplication> applications(UUID portalUserId, UUID grantId) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        return applicationRepo.findForCandidate(g.getTenantId(), g.getCandidateId()).stream().map(a -> {
            String title = requisitionRepo.findByTenantAndId(g.getTenantId(), a.getRequisitionId()).map(RecAgencyRequisition::getTitle).orElse("A role");
            return new MyApplication(a.getId(), title, RecCandidatePortalRules.statusFor(a.getStage()), a.getCreatedAt(), a.getUpdatedAt(),
                    !RecAgencyApplicationRules.FINISHED.contains(a.getStage()));
        }).toList();
    }

    // ── Open roles ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<OpenRole> openRoles(UUID portalUserId, UUID grantId) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        return requisitionRepo.findOpenForCandidates(g.getTenantId()).stream()
                .map(r -> new OpenRole(r.getId(), r.getTitle(), r.getLocation(), r.getEmploymentType(), r.getCandidateSummary(),
                        alreadyConsidered(g, r.getId())))
                .toList();
    }

    @Transactional
    public MyApplication apply(UUID portalUserId, UUID grantId, UUID requisitionId) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        RecAgencyRequisition r = requisitionRepo.findByTenantAndId(g.getTenantId(), requisitionId)
                .orElseThrow(() -> new ResourceNotFoundException("Role", requisitionId.toString()));
        RecAgencyCandidate c = candidateOf(g);
        LocalDate today = LocalDate.now();
        boolean consent = consentRepo.findForCandidate(g.getTenantId(), g.getCandidateId()).stream()
                .anyMatch(x -> "TALENT_DATABASE".equals(x.getPurpose()) && x.isValidOn(today));
        RecCandidateApplyRules.checkCanApply(r.getStatus(), r.isShowToCandidates(), c.getStatus(), consent, alreadyConsidered(g, requisitionId));
        RecAgencyApplication a = RecAgencyApplication.create(g.getTenantId(), requisitionId, c.getId(), "PORTAL", null);
        applicationRepo.save(a);
        log.info("Candidate applied via portal application={} requisition={} tenant={}", a.getId(), requisitionId, g.getTenantId());
        notifyApplied(g, c, r);
        return new MyApplication(a.getId(), r.getTitle(), RecCandidatePortalRules.statusFor(a.getStage()), a.getCreatedAt(), a.getUpdatedAt(), true);
    }

    /** Tells the agency, and confirms to the candidate. A mail problem never undoes the application. */
    private void notifyApplied(RecCandidatePortalGrant g, RecAgencyCandidate c, RecAgencyRequisition r) {
        try {
            RecAgencyProfile profile = profileRepo.findByTenantId(g.getTenantId()).orElse(null);
            String agency = profile == null ? "Recruitment agency" : profile.getAgencyName();
            if (profile != null && profile.getEmail() != null && !profile.getEmail().isBlank()) {
                emailService.send(profile.getEmail(), c.getFullName() + " applied for " + r.getTitle(),
                        EmailTemplates.candidateAppliedNotice(agency, c.getFullName(), r.getTitle(), frontendUrl + "/recruitment-agency"));
            }
            if (c.getEmail() != null && !c.getEmail().isBlank()) {
                emailService.send(c.getEmail(), "We received your application for " + r.getTitle(),
                        EmailTemplates.candidateApplicationReceived(c.getFullName(), agency, r.getTitle()));
            }
        } catch (Exception e) {
            log.warn("Could not send application emails application tenant={}: {}", g.getTenantId(), e.getMessage());
        }
    }

    @Transactional
    public MyApplication withdrawApplication(UUID portalUserId, UUID grantId, UUID applicationId, String reason) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        RecAgencyApplication a = applicationRepo.findByTenantAndId(g.getTenantId(), applicationId)
                .filter(x -> x.getCandidateId().equals(g.getCandidateId()))
                .orElseThrow(() -> new ResourceNotFoundException("Application", applicationId.toString()));
        RecAgencyApplicationRules.checkMove(a.getStage(), "WITHDRAWN");
        a.moveTo("WITHDRAWN", reason);
        applicationRepo.save(a);
        String title = requisitionRepo.findByTenantAndId(g.getTenantId(), a.getRequisitionId()).map(RecAgencyRequisition::getTitle).orElse("A role");
        return new MyApplication(a.getId(), title, RecCandidatePortalRules.statusFor(a.getStage()), a.getCreatedAt(), a.getUpdatedAt(), false);
    }

    private boolean alreadyConsidered(RecCandidatePortalGrant g, UUID requisitionId) {
        return applicationRepo.existsByRequisitionIdAndCandidateId(requisitionId, g.getCandidateId())
                || placementRepo.existsByRequisitionIdAndCandidateId(requisitionId, g.getCandidateId());
    }

    // ── Agency side: which roles candidates can see ──────────────────────────

    @Transactional(readOnly = true)
    public RoleVisibilityResponse visibility(TenantId tenantId, UUID requisitionId) {
        RecAgencyRequisition r = requisitionRepo.findByTenantAndId(tenantId.getValue(), requisitionId)
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", requisitionId.toString()));
        return new RoleVisibilityResponse(r.getId(), r.isShowToCandidates(), r.getCandidateSummary());
    }

    @Transactional
    public RoleVisibilityResponse setVisibility(TenantId tenantId, UUID requisitionId, RoleVisibilityRequest req) {
        RecAgencyRequisition r = requisitionRepo.findByTenantAndId(tenantId.getValue(), requisitionId)
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", requisitionId.toString()));
        RecCandidateApplyRules.checkVisibility(req.visible(), req.summary(), r.getStatus());
        r.setCandidateVisibility(req.visible(), req.summary());
        requisitionRepo.save(r);
        return new RoleVisibilityResponse(r.getId(), r.isShowToCandidates(), r.getCandidateSummary());
    }

    /** Everything the agency holds about the candidate that the candidate is meant to see, as one download. */
    @Transactional(readOnly = true)
    public MyDataExport export(UUID portalUserId, UUID grantId) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        return new MyDataExport(agencyName(g.getTenantId()), Instant.now(), toProfile(g, candidateOf(g)),
                consents(portalUserId, grantId), applications(portalUserId, grantId));
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private RecCandidatePortalGrant requireGrant(UUID portalUserId, UUID grantId) {
        return TenantSession.enter(grantRepo.findActiveByIdForUser(grantId, portalUserId)
                .orElseThrow(() -> new ResourceNotFoundException("CandidatePortalAccess", grantId.toString())), RecCandidatePortalGrant::getTenantId);
    }

    private RecAgencyCandidate candidateOf(RecCandidatePortalGrant g) {
        return candidateRepo.findByTenantAndId(g.getTenantId(), g.getCandidateId())
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", g.getCandidateId().toString()));
    }

    private String agencyName(UUID tenantId) {
        return profileRepo.findByTenantId(tenantId).map(RecAgencyProfile::getAgencyName).orElse("Recruitment agency");
    }

    private MyProfile toProfile(RecCandidatePortalGrant g, RecAgencyCandidate c) {
        return new MyProfile(g.getId(), agencyName(g.getTenantId()), c.getFullName(), c.getEmail(), c.getPhone(),
                c.getCurrentTitle(), c.getCurrentEmployer(), c.getSkills(), c.getCvFileName() != null,
                c.getSummary(), c.getCity(), c.getProvince(), c.isWillingToRelocate(), c.getNoticePeriod(), c.getExpectedSalary(),
                c.getWorkAuthorisation(), c.getWorkPermitExpiresOn(), c.getHighestQualification(), c.getYearsExperience(), c.getLinkedinUrl());
    }

    private CandidateAccessResponse toAccess(RecCandidatePortalGrant g) {
        return new CandidateAccessResponse(g.getId(), g.getInviteEmail(), g.getStatus(), g.getInvitedAt(), g.getAcceptedAt(), g.getRevokedAt());
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
