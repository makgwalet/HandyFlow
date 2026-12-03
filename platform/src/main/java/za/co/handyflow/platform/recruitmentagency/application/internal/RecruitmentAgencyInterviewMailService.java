package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateMessage;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterview;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewInvite;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewInvite.Kind;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyProfile;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.InviteResult;
import za.co.handyflow.platform.shared.EmailService;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Emails a candidate about an interview: the invitation (with a calendar file), a change of time, a cancellation, and the reminder.
 * It never throws for things that can go wrong in the ordinary way (no email address, a mail server that is down): it answers with
 * what happened, so the interview itself is never lost because an email was not sent. Every email sent is also noted in the
 * candidate's message log.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyInterviewMailService {

    private final RecAgencyInterviewRepository interviewRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyCandidateMessageRepository messageRepo;
    private final RecAgencyProfileRepository profileRepo;
    private final EmailService emailService;

    /** Where the app lives, for the reply link; without it the email goes out without one. */
    @Value("${app.frontend.url:}")
    private String frontendUrl;

    @Transactional
    public InviteResult send(UUID tenant, UUID interviewId, Kind kind, UUID userId, String userName) {
        Optional<RecAgencyInterview> found = interviewRepo.findByTenantAndId(tenant, interviewId);
        if (found.isEmpty()) return new InviteResult(false, "The interview could not be found");
        RecAgencyInterview interview = found.get();

        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenant, interview.getCandidateId()).orElse(null);
        if (candidate == null || "ERASED".equals(candidate.getStatus()) || "DO_NOT_CONTACT".equals(candidate.getStatus())) {
            return new InviteResult(false, "This candidate cannot be contacted, so no email was sent");
        }
        if (candidate.getEmail() == null || candidate.getEmail().isBlank()) {
            return new InviteResult(false, "No email address is recorded for this candidate, so no email was sent");
        }
        String role = requisitionRepo.findByTenantAndId(tenant, interview.getRequisitionId()).map(RecAgencyRequisition::getTitle).orElse(null);
        RecAgencyProfile agency = profileRepo.findByTenantId(tenant).orElse(null);

        boolean reminder = kind == Kind.REMINDER;
        int sequence = reminder ? interview.getInviteSequence() : interview.getInviteSequence() + 1;
        String replyUrl = kind == Kind.CANCEL ? null : RecruitmentAgencyInterviewReplyService.replyUrl(frontendUrl, interview.ensureResponseToken());
        RecAgencyInterviewInvite.Email mail = RecAgencyInterviewInvite.build(kind, new RecAgencyInterviewInvite.Details(
                interview.getId(), sequence, agency == null ? null : agency.getAgencyName(), agency == null ? null : agency.getEmail(),
                agency == null ? null : agency.getPhone(), candidate.getFullName(), candidate.getEmail(), role, interview.getRoundNumber(),
                interview.getKind(), interview.getScheduledAt(), interview.getDurationMinutes(), interview.getLocation(), interview.getInterviewer(),
                replyUrl));

        try {
            emailService.sendMessageNow(new EmailService.Outgoing(candidate.getEmail().trim(), mail.subject(), mail.html(), mail.text(),
                    agency == null ? null : agency.getAgencyName(), agency == null ? null : agency.getEmail(),
                    List.of(new EmailService.Attachment("interview.ics", mail.ics().getBytes(StandardCharsets.UTF_8),
                            "text/calendar; charset=UTF-8; method=" + mail.icsMethod())), List.of()));
        } catch (Exception e) {
            log.error("Interview email failed interview={} kind={}: {}", interview.getId(), kind, e.getMessage());
            return new InviteResult(false, "The email could not be sent. Try again in a few minutes.");
        }

        if (reminder) interview.markReminded(); else interview.markInvited();
        String what = switch (kind) {
            case INVITE -> "Interview invitation emailed";
            case UPDATE -> "New interview time emailed";
            case CANCEL -> "Interview cancellation emailed";
            case REMINDER -> "Interview reminder emailed";
        };
        messageRepo.save(RecAgencyCandidateMessage.log(tenant, candidate.getId(), interview.getRequisitionId(), "EMAIL", "SENT",
                what + " for " + (role == null ? "the role" : role) + ", " + RecAgencyInterviewInvite.whenText(interview.getScheduledAt()),
                Instant.now(), userId, userName == null ? "Automatic reminder" : userName));
        return new InviteResult(true, "Email sent to " + candidate.getEmail().trim());
    }

    /** For the hourly sweep: re-checks the interview is still booked and not yet reminded, then sends the reminder. */
    @Transactional
    public boolean sendReminder(UUID tenant, UUID interviewId) {
        RecAgencyInterview interview = interviewRepo.findByTenantAndId(tenant, interviewId).orElse(null);
        if (interview == null || !"SCHEDULED".equals(interview.getStatus()) || interview.getReminderSentAt() != null
                || !interview.wasInvited() || interview.getScheduledAt().isBefore(Instant.now())) return false;
        return send(tenant, interviewId, Kind.REMINDER, null, null).sent();
    }
}
