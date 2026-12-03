package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.InviteResult;
import za.co.handyflow.platform.shared.SmsService;

import java.time.Instant;
import java.util.UUID;

/**
 * Texts a candidate the details of an interview and the link to confirm or decline it. Like the email, it never throws for the
 * ordinary things that go wrong (no phone number, a provider that is down): it says what happened. A text is sent when someone
 * presses the button, never automatically, and is noted in the candidate's message log.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyInterviewSmsService {

    private final RecAgencyInterviewRepository interviewRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyCandidateMessageRepository messageRepo;
    private final RecAgencyProfileRepository profileRepo;
    private final SmsService smsService;

    @Value("${app.frontend.url:}")
    private String frontendUrl;

    @Transactional
    public InviteResult send(UUID tenant, UUID interviewId, UUID userId, String userName) {
        RecAgencyInterview interview = interviewRepo.findByTenantAndId(tenant, interviewId).orElse(null);
        if (interview == null) return new InviteResult(false, "The interview could not be found");
        if (!"SCHEDULED".equals(interview.getStatus())) return new InviteResult(false, "Only a booked interview can be texted");
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenant, interview.getCandidateId()).orElse(null);
        if (candidate == null || "ERASED".equals(candidate.getStatus()) || "DO_NOT_CONTACT".equals(candidate.getStatus())) {
            return new InviteResult(false, "This candidate cannot be contacted, so no text was sent");
        }
        if (candidate.getPhone() == null || candidate.getPhone().isBlank()) {
            return new InviteResult(false, "No phone number is recorded for this candidate, so no text was sent");
        }
        String role = requisitionRepo.findByTenantAndId(tenant, interview.getRequisitionId()).map(RecAgencyRequisition::getTitle).orElse(null);
        RecAgencyProfile agency = profileRepo.findByTenantId(tenant).orElse(null);
        String text = RecAgencyInterviewInvite.smsText(new RecAgencyInterviewInvite.Details(
                interview.getId(), interview.getInviteSequence(), agency == null ? null : agency.getAgencyName(), null, null,
                candidate.getFullName(), null, role, interview.getRoundNumber(), interview.getKind(), interview.getScheduledAt(),
                interview.getDurationMinutes(), interview.getLocation(), interview.getInterviewer(),
                RecruitmentAgencyInterviewReplyService.replyUrl(frontendUrl, interview.ensureResponseToken())));
        boolean sent;
        try {
            sent = smsService.send(candidate.getPhone().trim(), text);
        } catch (Exception e) {
            log.error("Interview SMS failed interview={}: {}", interview.getId(), e.getMessage());
            sent = false;
        }
        if (!sent) return new InviteResult(false, "The text could not be sent. Try again in a few minutes.");
        interview.markTexted();
        messageRepo.save(RecAgencyCandidateMessage.log(tenant, candidate.getId(), interview.getRequisitionId(), "SMS", "SENT",
                "Interview details texted for " + (role == null ? "the role" : role) + ", " + RecAgencyInterviewInvite.whenText(interview.getScheduledAt()),
                Instant.now(), userId, userName));
        return new InviteResult(true, "Text sent to " + candidate.getPhone().trim());
    }
}
