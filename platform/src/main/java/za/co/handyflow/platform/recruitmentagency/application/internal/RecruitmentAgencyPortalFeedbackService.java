package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.FeedbackDtos.PortalFeedback;
import za.co.handyflow.platform.recruitmentagency.dto.FeedbackDtos.PortalFeedbackRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.TenantSession;

import java.util.List;
import java.util.UUID;

/**
 * A client tells the agency what it thinks of a candidate put forward to it, through the client portal. The tenant comes from the
 * client's grant, and a candidate is only reachable if there is a placement of that candidate with this client. The agency is
 * emailed so nobody has to be watching the screen; a failed email never loses the feedback.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyPortalFeedbackService {

    private final RecPortalAccessGrantRepository grants;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyClientFeedbackRepository feedbackRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyProfileRepository profileRepo;
    private final PortalUserRepository portalUsers;
    private final EmailService emailService;

    /** What this client has already said, newest first. */
    @Transactional(readOnly = true)
    public List<PortalFeedback> mine(UUID portalUserId, UUID clientId) {
        RecPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        return feedbackRepo.findForClient(grant.getTenantId(), clientId).stream().map(RecruitmentAgencyPortalFeedbackService::toPortal).toList();
    }

    @Transactional
    public PortalFeedback give(UUID portalUserId, UUID clientId, UUID placementId, PortalFeedbackRequest req) {
        RecPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        UUID tenant = grant.getTenantId();
        RecAgencyPlacement placement = placementRepo.findByTenantAndId(tenant, placementId).filter(p -> p.getClientId().equals(clientId))
                .orElseThrow(() -> new HandyFlowException("Candidate not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenant, placement.getCandidateId()).orElse(null);
        if (candidate == null || "ERASED".equals(candidate.getStatus())) throw new HandyFlowException("Candidate not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        String name = portalUsers.findById(portalUserId).map(u -> u.getFullName() != null && !u.getFullName().isBlank() ? u.getFullName() : u.getEmail())
                .orElse(grant.getInviteEmail());
        var clean = RecAgencyClientFeedbackRules.check(req == null ? null : req.verdict(), req == null ? null : req.rating(),
                req == null ? null : req.comment(), name);
        RecAgencyClientFeedback f = RecAgencyClientFeedback.record(placement, null, clean, RecAgencyClientFeedbackRules.CLIENT_PORTAL, null, portalUserId);
        feedbackRepo.save(f);
        tellAgency(tenant, candidate, placement, f);
        return toPortal(f);
    }

    private void tellAgency(UUID tenant, RecAgencyCandidate candidate, RecAgencyPlacement placement, RecAgencyClientFeedback f) {
        RecAgencyProfile agency = profileRepo.findByTenantId(tenant).orElse(null);
        if (agency == null || agency.getEmail() == null || agency.getEmail().isBlank()) return;
        String role = requisitionRepo.findByTenantAndId(tenant, placement.getRequisitionId()).map(RecAgencyRequisition::getTitle).orElse("a role");
        String verdict = switch (f.getVerdict()) { case "PROCEED" -> "wants to proceed with"; case "HOLD" -> "has put on hold"; default -> "has rejected"; };
        String text = f.getGivenByName() + " " + verdict + " " + candidate.getFullName() + " for " + role + "."
                + (f.getComment() == null ? "" : "\n\nThey wrote: " + f.getComment()) + "\n\nOpen the candidate in HandyFlow to see it with the rest of their history.";
        String html = "<p>" + esc(f.getGivenByName()) + " " + verdict + " " + esc(candidate.getFullName()) + " for " + esc(role) + ".</p>"
                + (f.getComment() == null ? "" : "<p>They wrote: " + esc(f.getComment()) + "</p>")
                + "<p>Open the candidate in HandyFlow to see it with the rest of their history.</p>";
        try {
            emailService.sendMessageNow(new EmailService.Outgoing(agency.getEmail().trim(), "Client feedback: " + candidate.getFullName() + ", " + role, html, text,
                    "HandyFlow", null, List.of(), List.of()));
        } catch (Exception e) {
            log.error("Could not tell the agency about client feedback {}: {}", f.getId(), e.getMessage());
        }
    }

    private RecPortalAccessGrant requireAccess(UUID portalUserId, UUID clientId) {
        return TenantSession.enter(grants.findActiveGrant(portalUserId, clientId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS")), RecPortalAccessGrant::getTenantId);
    }

    private static PortalFeedback toPortal(RecAgencyClientFeedback f) {
        return new PortalFeedback(f.getId(), f.getPlacementId(), f.getVerdict(), f.getRating(), f.getComment(), f.getGivenByName(), f.getCreatedAt());
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
