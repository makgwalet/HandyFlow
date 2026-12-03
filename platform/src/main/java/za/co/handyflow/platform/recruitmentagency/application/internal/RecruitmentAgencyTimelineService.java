package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTimelineRules.Event;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.TimelineDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.ZoneId;
import java.util.*;

import static za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTimelineRules.brief;
import static za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTimelineRules.stage;

/** One timeline for a candidate, put together from the other screens' records. It only reads; nothing here is stored twice. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyTimelineService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyApplicationRepository applicationRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyPlacementStageHistoryRepository stageHistoryRepo;
    private final RecAgencyInterviewRepository interviewRepo;
    private final RecAgencyAssessmentRepository assessmentRepo;
    private final RecAgencyCandidateMessageRepository messageRepo;
    private final RecAgencyClientFeedbackRepository feedbackRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyClientRepository clientRepo;

    @Transactional(readOnly = true)
    public TimelineResponse forCandidate(TenantId tenantId, UUID candidateId) {
        UUID tenant = tenantId.getValue();
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenant, candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));

        Map<UUID, String> roles = new HashMap<>();
        for (RecAgencyRequisition r : requisitionRepo.findAllForTenant(tenant)) roles.put(r.getId(), r.getTitle());
        Map<UUID, String> clients = new HashMap<>();
        for (RecAgencyClient c : clientRepo.findAllForTenant(tenant)) clients.put(c.getId(), c.getTradingName());

        List<Event> all = new ArrayList<>();
        all.add(new Event(candidate.getCreatedAt(), "CANDIDATE", "Added to the agency", null, null));

        for (RecAgencyApplication a : applicationRepo.findForCandidate(tenant, candidateId)) {
            String role = roles.get(a.getRequisitionId());
            all.add(new Event(a.getCreatedAt(), "APPLICATION", "Applied" + (role != null ? " for " + role : ""), a.getSource() == null ? null : "Source: " + a.getSource(), role));
            if ("REJECTED".equals(a.getStage()) || "WITHDRAWN".equals(a.getStage())) {
                all.add(new Event(a.getUpdatedAt(), "APPLICATION", "Application " + stage(a.getStage()), brief(a.getRejectionReason()), role));
            }
        }

        List<RecAgencyPlacement> placements = placementRepo.findByCandidate(candidateId).stream().filter(p -> tenant.equals(p.getTenantId())).toList();
        Map<UUID, RecAgencyPlacement> byId = new HashMap<>();
        for (RecAgencyPlacement p : placements) byId.put(p.getId(), p);
        if (!byId.isEmpty()) {
            for (RecAgencyPlacementStageHistory h : stageHistoryRepo.findForPlacements(byId.keySet())) {
                RecAgencyPlacement p = byId.get(h.getPlacementId());
                String role = roles.get(p.getRequisitionId());
                String client = clients.get(p.getClientId());
                String where = (client != null ? client : "client") + (role != null ? ", " + role : "");
                String title = h.getFromStage() == null ? "Put forward to " + where : "Moved to " + stage(h.getToStage()) + " (" + where + ")";
                all.add(new Event(h.getChangedAt(), "PLACEMENT", title, brief(h.getNotes()), role));
            }
        }

        for (RecAgencyInterview i : interviewRepo.findForCandidate(tenant, candidateId)) {
            String role = roles.get(i.getRequisitionId());
            String what = "Round " + i.getRoundNumber() + " " + stage(i.getKind()) + " interview";
            String status = "SCHEDULED".equals(i.getStatus()) ? "" : " (" + stage(i.getStatus()) + ")";
            all.add(new Event(i.getScheduledAt(), "INTERVIEW", what + status, i.getInterviewer() == null ? null : "With " + i.getInterviewer(), role));
            if (i.getCandidateResponse() != null) {
                all.add(new Event(i.getCandidateResponseAt(), "INTERVIEW", "Candidate " + stage(i.getCandidateResponse()) + " the " + stage(i.getKind()) + " interview",
                        brief(i.getCandidateResponseNote()), role));
            }
            if (i.getResultRecordedAt() != null) {
                String d = "Rating " + i.getResultRating() + " / 5" + (i.getResultRecommendation() == null ? "" : ", " + stage(i.getResultRecommendation()));
                all.add(new Event(i.getResultRecordedAt(), "INTERVIEW", "Interview result recorded", d, role));
            }
        }

        for (RecAgencyAssessment a : assessmentRepo.findForCandidate(tenant, candidateId)) {
            String role = a.getRequisitionId() == null ? null : roles.get(a.getRequisitionId());
            String state = "PENDING".equals(a.getStatus()) ? "booked" : a.getResult() == null ? "done" : stage(a.getResult());
            all.add(new Event(a.getAssessedOn().atStartOfDay(SAST).toInstant(), "ASSESSMENT", a.getTitle() + " (" + state + ")", null, role));
        }

        for (RecAgencyCandidateMessage m : messageRepo.findForCandidate(tenant, candidateId)) {
            String role = m.getRequisitionId() == null ? null : roles.get(m.getRequisitionId());
            String dir = "IN".equals(m.getDirection()) ? "from the candidate" : "to the candidate";
            all.add(new Event(m.getOccurredAt(), "MESSAGE", stage(m.getChannel()) + " " + dir, brief(m.getSummary()), role));
        }

        for (RecAgencyClientFeedback f : feedbackRepo.findForCandidate(tenant, candidateId)) {
            String role = roles.get(f.getRequisitionId());
            String client = clients.get(f.getClientId());
            String d = f.getComment() != null ? brief(f.getComment()) : null;
            all.add(new Event(f.getCreatedAt(), "FEEDBACK", (client != null ? client : "Client") + " feedback: " + stage(f.getVerdict()), d, role));
        }

        List<Event> merged = RecAgencyTimelineRules.merge(all, Integer.MAX_VALUE);
        List<TimelineEvent> shown = merged.stream().limit(RecAgencyTimelineRules.DEFAULT_LIMIT)
                .map(e -> new TimelineEvent(e.at(), e.kind(), e.title(), e.detail(), e.roleTitle())).toList();
        return new TimelineResponse(shown, merged.size());
    }
}
