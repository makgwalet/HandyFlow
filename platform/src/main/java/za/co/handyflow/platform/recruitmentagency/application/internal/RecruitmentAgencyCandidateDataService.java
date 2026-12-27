package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.DataRequestDtos.*;
import za.co.handyflow.platform.shared.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What a candidate can do about their own data from the portal (upload their CV, ask for their details to be erased), and how the
 * agency answers an erasure request. Erasing removes everything that identifies the person but keeps the record, so placements and
 * invoices that refer to it stay whole.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyCandidateDataService {

    private static final Set<String> OPEN_APPLICATION = Set.of("APPLIED", "SCREENING", "SHORTLISTED");

    private final RecCandidatePortalGrantRepository grantRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyErasureRequestRepository erasureRepo;
    private final RecAgencyApplicationRepository applicationRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyCandidateConsentRepository consentRepo;
    private final RecAgencyCvAccessLogRepository cvAccessRepo;
    private final PortalUserRepository portalUserRepo;
    private final EvidenceFacade evidenceFacade;
    private final RecAgencyInterviewRepository interviewRepo;
    private final RecAgencyCandidateMessageRepository messageRepo;
    private final RecruitmentAgencyAssessmentService assessmentService;
    private final RecruitmentAgencyFeedbackService feedbackService;

    // ── Candidate side ───────────────────────────────────────────────────────

    /** The candidate replaces their own CV. The file goes where the agency's own uploads go, and the upload is logged like any other. */
    @Transactional
    public String uploadMyCv(UUID portalUserId, UUID grantId, MultipartFile file) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        RecCandidatePortalRules.checkCvFile(file == null ? null : file.getOriginalFilename(), file == null ? 0 : file.getSize());
        RecAgencyCandidate c = candidateOf(g);
        String name = portalUserRepo.findById(portalUserId).map(PortalUser::getFullName).orElse("Candidate");
        EvidenceResponse evidence = evidenceFacade.attach(TenantId.of(g.getTenantId()), file, "CV", "recruitmentagency", "Candidate",
                c.getId(), null, portalUserId, name);
        c.attachCvEvidence(evidence.id(), evidence.fileName());
        candidateRepo.save(c);
        cvAccessRepo.save(RecAgencyCvAccessLog.record(g.getTenantId(), c.getId(), "UPLOADED", portalUserId, name));
        log.info("Candidate uploaded own CV candidate={} tenant={}", c.getId(), g.getTenantId());
        return evidence.fileName();
    }

    @Transactional
    public MyErasureRequest askErasure(UUID portalUserId, UUID grantId, String reason) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        RecAgencyCandidate c = candidateOf(g);
        boolean pending = erasureRepo.findForCandidate(g.getTenantId(), c.getId()).stream()
                .anyMatch(r -> RecAgencyErasureRules.PENDING.equals(r.getStatus()));
        RecAgencyErasureRules.checkCanRequest(c.getStatus(), pending);
        RecAgencyErasureRequest r = RecAgencyErasureRequest.request(g.getTenantId(), c.getId(), portalUserId,
                reason == null || reason.isBlank() ? null : reason.trim());
        erasureRepo.save(r);
        log.info("Erasure requested candidate={} tenant={}", c.getId(), g.getTenantId());
        return toMine(r);
    }

    /** The candidate's most recent request, or null when they have not made one. */
    @Transactional(readOnly = true)
    public MyErasureRequest myErasure(UUID portalUserId, UUID grantId) {
        RecCandidatePortalGrant g = requireGrant(portalUserId, grantId);
        return erasureRepo.findForCandidate(g.getTenantId(), g.getCandidateId()).stream().findFirst().map(this::toMine).orElse(null);
    }

    // ── Agency side ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ErasureRequestRow> list(TenantId tenantId) {
        return erasureRepo.findAllForTenant(tenantId.getValue()).stream().map(r -> toRow(tenantId.getValue(), r)).toList();
    }

    @Transactional
    public ErasureRequestRow complete(TenantId tenantId, UUID requestId, String note, UUID userId, String userName) {
        RecAgencyErasureRequest r = find(tenantId, requestId);
        UUID tenant = tenantId.getValue();
        RecAgencyCandidate c = candidateRepo.findByTenantAndId(tenant, r.getCandidateId())
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", r.getCandidateId().toString()));
        RecAgencyErasureRules.checkCanComplete(r.getStatus(), openApplications(tenant, c.getId()), liveEngagements(c.getId()));

        UUID cvEvidence = c.getCvEvidenceId();
        // Nothing may be used from now on: every agreement the candidate gave is withdrawn and their portal access ends.
        for (RecAgencyCandidateConsent consent : consentRepo.findForCandidate(tenant, c.getId())) {
            if (consent.getWithdrawnAt() == null) consent.withdraw("Details erased at the candidate's request", userId);
        }
        for (RecCandidatePortalGrant grant : grantRepo.findForCandidate(tenant, c.getId())) {
            if (!"REVOKED".equals(grant.getStatus())) grant.revoke(userId);
        }
        c.erase();
        candidateRepo.save(c);
        // What was written about the person goes too: notes on their interviews and the log of what was said to them.
        messageRepo.deleteForCandidate(tenant, c.getId());
        for (RecAgencyInterview interview : interviewRepo.findForCandidate(tenant, c.getId())) interview.clearPersonalNotes();
        assessmentService.eraseFor(tenantId, c.getId());
        feedbackService.eraseFor(tenantId, c.getId());
        if (cvEvidence != null) {
            try {
                evidenceFacade.detachScoped(tenantId, "recruitmentagency", "Candidate", cvEvidence);
            } catch (Exception e) {
                // The person's record is already clear of the file; a leftover file is reported, not hidden.
                log.error("Erased candidate={} but could not remove the CV file evidence={}: {}", c.getId(), cvEvidence, e.getMessage(), e);
            }
        }
        r.complete(userId, userName, blankToNull(note));
        erasureRepo.save(r);
        log.info("Candidate erased candidate={} tenant={} by={}", c.getId(), tenant, userId);
        return toRow(tenant, r);
    }

    @Transactional
    public ErasureRequestRow refuse(TenantId tenantId, UUID requestId, String note, UUID userId, String userName) {
        RecAgencyErasureRequest r = find(tenantId, requestId);
        RecAgencyErasureRules.checkCanRefuse(r.getStatus(), note);
        r.refuse(userId, userName, note.trim());
        erasureRepo.save(r);
        return toRow(tenantId.getValue(), r);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private int openApplications(UUID tenant, UUID candidateId) {
        return (int) applicationRepo.findForCandidate(tenant, candidateId).stream().filter(a -> OPEN_APPLICATION.contains(a.getStage())).count();
    }

    private int liveEngagements(UUID candidateId) {
        return (int) placementRepo.findByCandidate(candidateId).stream().filter(p -> !p.isTerminal()).count();
    }

    private RecAgencyErasureRequest find(TenantId tenantId, UUID id) {
        return erasureRepo.findByTenantAndId(tenantId.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("ErasureRequest", id.toString()));
    }

    private RecCandidatePortalGrant requireGrant(UUID portalUserId, UUID grantId) {
        return TenantSession.enter(grantRepo.findActiveByIdForUser(grantId, portalUserId)
                .orElseThrow(() -> new ResourceNotFoundException("CandidatePortalAccess", grantId.toString())), RecCandidatePortalGrant::getTenantId);
    }

    private RecAgencyCandidate candidateOf(RecCandidatePortalGrant g) {
        return candidateRepo.findByTenantAndId(g.getTenantId(), g.getCandidateId())
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", g.getCandidateId().toString()));
    }

    private MyErasureRequest toMine(RecAgencyErasureRequest r) {
        return new MyErasureRequest(r.getId(), r.getStatus(), r.getRequestedAt(), r.getDecidedAt(), r.getDecisionNote());
    }

    private ErasureRequestRow toRow(UUID tenant, RecAgencyErasureRequest r) {
        String name = candidateRepo.findByTenantAndId(tenant, r.getCandidateId()).map(RecAgencyCandidate::getFullName).orElse("Unknown candidate");
        boolean pending = RecAgencyErasureRules.PENDING.equals(r.getStatus());
        int open = pending ? openApplications(tenant, r.getCandidateId()) : 0;
        int live = pending ? liveEngagements(r.getCandidateId()) : 0;
        return new ErasureRequestRow(r.getId(), r.getCandidateId(), name, r.getStatus(), r.getRequestedAt(), r.getReason(), r.getDecidedAt(),
                r.getDecidedByName(), r.getDecisionNote(), open, live, pending ? RecAgencyErasureRules.blocker(open, live) : null);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
