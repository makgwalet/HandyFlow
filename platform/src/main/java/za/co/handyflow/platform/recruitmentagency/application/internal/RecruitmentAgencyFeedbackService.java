package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.FeedbackDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/** What clients said about candidates put forward to them, as the recruiter records it. The client's own entries come through the portal service. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyFeedbackService {

    private final RecAgencyClientFeedbackRepository feedbackRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyClientRepository clientRepo;
    private final RecAgencyInterviewRepository interviewRepo;

    @Transactional(readOnly = true)
    public List<FeedbackResponse> forCandidate(TenantId tenantId, UUID candidateId) {
        UUID tenant = tenantId.getValue();
        candidateRepo.findByTenantAndId(tenant, candidateId).orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));
        Map<UUID, String> roles = new HashMap<>();
        for (RecAgencyRequisition r : requisitionRepo.findAllForTenant(tenant)) roles.put(r.getId(), r.getTitle());
        Map<UUID, String> clients = new HashMap<>();
        for (RecAgencyClient c : clientRepo.findAllForTenant(tenant)) clients.put(c.getId(), c.getTradingName());
        return feedbackRepo.findForCandidate(tenant, candidateId).stream().map(f -> toResponse(f, roles, clients)).toList();
    }

    @Transactional
    public FeedbackResponse record(TenantId tenantId, UUID candidateId, RecordFeedbackRequest req, String userName) {
        UUID tenant = tenantId.getValue();
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenant, candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));
        if ("ERASED".equals(candidate.getStatus())) throw new IllegalStateException("This candidate's details have been erased");
        if (req.placementId() == null) throw new IllegalArgumentException("Choose the role the feedback is about");
        RecAgencyPlacement placement = placementRepo.findByTenantAndId(tenant, req.placementId())
                .filter(p -> p.getCandidateId().equals(candidateId))
                .orElseThrow(() -> new ResourceNotFoundException("Placement", req.placementId().toString()));
        UUID interviewId = null;
        if (req.interviewId() != null) {
            RecAgencyInterview interview = interviewRepo.findByTenantAndId(tenant, req.interviewId())
                    .filter(i -> i.getCandidateId().equals(candidateId) && i.getRequisitionId().equals(placement.getRequisitionId()))
                    .orElseThrow(() -> new IllegalArgumentException("That interview is not for this candidate on this role"));
            interviewId = interview.getId();
        }
        var clean = RecAgencyClientFeedbackRules.check(req.verdict(), req.rating(), req.comment(), req.givenByName());
        RecAgencyClientFeedback f = RecAgencyClientFeedback.record(placement, interviewId, clean, RecAgencyClientFeedbackRules.RECRUITER, userName, null);
        feedbackRepo.save(f);
        Map<UUID, String> roles = new HashMap<>();
        requisitionRepo.findByTenantAndId(tenant, f.getRequisitionId()).ifPresent(r -> roles.put(r.getId(), r.getTitle()));
        Map<UUID, String> clients = new HashMap<>();
        clientRepo.findById(f.getClientId()).ifPresent(c -> clients.put(c.getId(), c.getTradingName()));
        return toResponse(f, roles, clients);
    }

    /** For erasure: what was said about the person goes. Returns how many entries were cleared. */
    @Transactional
    public int eraseFor(TenantId tenantId, UUID candidateId) {
        List<RecAgencyClientFeedback> all = feedbackRepo.findForCandidate(tenantId.getValue(), candidateId);
        for (RecAgencyClientFeedback f : all) f.clearPersonalDetails();
        feedbackRepo.saveAll(all);
        return all.size();
    }

    static FeedbackResponse toResponse(RecAgencyClientFeedback f, Map<UUID, String> roles, Map<UUID, String> clients) {
        return new FeedbackResponse(f.getId(), f.getPlacementId(), f.getCandidateId(), f.getRequisitionId(), roles.getOrDefault(f.getRequisitionId(), "Role"),
                f.getClientId(), clients.getOrDefault(f.getClientId(), "Client"), f.getInterviewId(), f.getVerdict(), f.getRating(), f.getComment(),
                f.getGivenByName(), f.getSource(), f.getRecordedByName(), f.getCreatedAt());
    }
}
