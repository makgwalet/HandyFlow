package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Candidates being considered for a role. An application is the step before the client sees anyone: add, screen, shortlist, then submit.
 * Submitting goes through the same checks as a direct submission (consent, agreement) and creates the placement.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyApplicationService {

    private final RecAgencyApplicationRepository applicationRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecruitmentAgencyService agencyService;

    @Transactional(readOnly = true)
    public List<ApplicationResponse> list(TenantId tenantId, UUID requisitionId) {
        findRequisition(tenantId, requisitionId);
        return applicationRepo.findForRequisition(tenantId.getValue(), requisitionId).stream().map(this::toResponse).toList();
    }

    @Transactional
    public ApplicationResponse add(TenantId tenantId, UUID requisitionId, AddApplicationRequest req, UUID userId) {
        RecAgencyRequisition requisition = findRequisition(tenantId, requisitionId);
        if (!"OPEN".equals(requisition.getStatus())) {
            throw new HandyFlowException("Candidates can only be added to an OPEN requisition: this one is " + requisition.getStatus(),
                    HttpStatus.CONFLICT, "REQUISITION_NOT_OPEN");
        }
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenantId.getValue(), req.candidateId())
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", req.candidateId().toString()));
        String source = req.source() == null || req.source().isBlank() ? null : req.source().trim().toUpperCase(java.util.Locale.ROOT);
        RecAgencyApplicationRules.checkSource(source);
        if ("DO_NOT_CONTACT".equals(candidate.getStatus())) {
            throw new HandyFlowException("This candidate is marked do-not-contact", HttpStatus.CONFLICT, "CANDIDATE_DO_NOT_CONTACT");
        }
        if (applicationRepo.existsByRequisitionIdAndCandidateId(requisitionId, candidate.getId())
                || placementRepo.existsByRequisitionIdAndCandidateId(requisitionId, candidate.getId())) {
            throw new HandyFlowException("This candidate is already being considered for this role", HttpStatus.CONFLICT, "ALREADY_APPLIED");
        }
        RecAgencyApplication a = RecAgencyApplication.create(tenantId.getValue(), requisitionId, candidate.getId(), source, userId);
        applicationRepo.save(a);
        log.info("Application added id={} requisition={} candidate={} tenant={}", a.getId(), requisitionId, candidate.getId(), tenantId.getValue());
        return toResponse(a);
    }

    @Transactional
    public ApplicationResponse screen(TenantId tenantId, UUID id, ScreenApplicationRequest req) {
        RecAgencyApplication a = find(tenantId, id);
        RecAgencyApplicationRules.checkCanScreen(a.getStage());
        RecAgencyApplicationRules.checkScore(req.score());
        a.screen(req.score(), req.notes());
        applicationRepo.save(a);
        return toResponse(a);
    }

    @Transactional
    public ApplicationResponse move(TenantId tenantId, UUID id, MoveApplicationRequest req) {
        RecAgencyApplication a = find(tenantId, id);
        String to = RecAgencyApplicationRules.checkMove(a.getStage(), req.toStage());
        RecAgencyApplicationRules.checkReason(to, req.reason());
        a.moveTo(to, req.reason());
        applicationRepo.save(a);
        log.info("Application id={} moved to {} tenant={}", id, to, tenantId.getValue());
        return toResponse(a);
    }

    /** Sends a shortlisted candidate to the client. Refused, and the application left as it was, if the agency's checks fail. */
    @Transactional
    public ApplicationResponse submit(TenantId tenantId, UUID id, UUID userId) {
        RecAgencyApplication a = find(tenantId, id);
        RecAgencyApplicationRules.checkCanSubmit(a.getStage());
        PlacementResponse placement = agencyService.submitCandidate(tenantId, a.getRequisitionId(),
                new SubmitCandidateRequest(a.getCandidateId()), userId);
        a.markSubmitted(placement.id());
        applicationRepo.save(a);
        log.info("Application id={} submitted as placement={} tenant={}", id, placement.id(), tenantId.getValue());
        return toResponse(a);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private RecAgencyRequisition findRequisition(TenantId tenantId, UUID id) {
        return requisitionRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", id.toString()));
    }

    private RecAgencyApplication find(TenantId tenantId, UUID id) {
        return applicationRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Application", id.toString()));
    }

    private ApplicationResponse toResponse(RecAgencyApplication a) {
        RecAgencyCandidate c = candidateRepo.findById(a.getCandidateId()).orElse(null);
        return new ApplicationResponse(a.getId(), a.getRequisitionId(), a.getCandidateId(),
                c != null ? c.getFullName() : "Unknown", c != null ? c.getCurrentTitle() : null,
                a.getStage(), a.getSource(), a.getScreeningScore(), a.getScreeningNotes(), a.getRejectionReason(),
                a.getPlacementId(), a.getCreatedAt(), a.getUpdatedAt());
    }
}
