package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.PublicInterview;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The candidate's side of an interview: the page behind the link in the email or text, where they confirm or say they cannot make
 * it. The link's secret is the only credential, so everything it shows is limited to what the candidate was already sent (never the
 * client), a wrong or unknown secret looks the same as an erased candidate, and answering never changes the interview itself: the
 * recruiter sees the answer and decides. A decline emails the agency so nobody has to be watching the screen.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyInterviewReplyService {

    private final RecAgencyInterviewRepository interviewRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyCandidateMessageRepository messageRepo;
    private final RecAgencyProfileRepository profileRepo;
    private final EmailService emailService;

    /** The link for an interview, or null when the app's address is not configured. */
    public static String replyUrl(String frontendUrl, String token) {
        if (frontendUrl == null || frontendUrl.isBlank() || token == null) return null;
        String base = frontendUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/interview-reply/" + token;
    }

    @Transactional(readOnly = true)
    public PublicInterview view(String token) {
        Found f = find(token);
        return toView(f);
    }

    @Transactional
    public PublicInterview answer(String token, String answer, String note) {
        Found f = find(token);
        try {
            f.interview().candidateRespond(answer, note);
        } catch (IllegalStateException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.CONFLICT, "CLOSED");
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "INVALID");
        }
        interviewRepo.save(f.interview());
        boolean declined = "DECLINED".equals(answer);
        String role = f.role() == null ? "the role" : f.role();
        String when = RecAgencyInterviewInvite.whenText(f.interview().getScheduledAt());
        messageRepo.save(RecAgencyCandidateMessage.log(f.interview().getTenantId(), f.candidate().getId(), f.interview().getRequisitionId(), "OTHER", "RECEIVED",
                (declined ? "Candidate said they cannot make the interview" : "Candidate confirmed the interview") + " for " + role + ", " + when
                        + " (from the reply link)" + (f.interview().getCandidateResponseNote() == null ? "" : ": " + f.interview().getCandidateResponseNote()),
                Instant.now(), null, "Candidate (reply link)"));
        if (declined) tellAgency(f, role, when);
        return toView(new Found(f.interview(), f.candidate(), f.role(), f.agency()));
    }

    private void tellAgency(Found f, String role, String when) {
        RecAgencyProfile agency = f.agency();
        if (agency == null || agency.getEmail() == null || agency.getEmail().isBlank()) return;
        String name = f.candidate().getFullName();
        String note = f.interview().getCandidateResponseNote();
        String text = name + " has said they cannot make the interview for " + role + " on " + when + "." + (note == null ? "" : "\n\nThey wrote: " + note)
                + "\n\nThe interview has not been changed. Open it in HandyFlow to move or cancel it.";
        String html = "<p>" + esc(name) + " has said they cannot make the interview for " + esc(role) + " on " + esc(when) + ".</p>"
                + (note == null ? "" : "<p>They wrote: " + esc(note) + "</p>")
                + "<p>The interview has not been changed. Open it in HandyFlow to move or cancel it.</p>";
        try {
            emailService.sendMessageNow(new EmailService.Outgoing(agency.getEmail().trim(), "Interview declined: " + name + ", " + role, html, text,
                    "HandyFlow", null, List.of(), List.of()));
        } catch (Exception e) {
            // the answer is saved and shows on the interview; a failed notice must not undo it
            log.error("Could not tell the agency about a declined interview {}: {}", f.interview().getId(), e.getMessage());
        }
    }

    private PublicInterview toView(Found f) {
        RecAgencyInterview i = f.interview();
        RecAgencyProfile a = f.agency();
        return new PublicInterview(RecAgencyInterviewInvite.firstName(f.candidate().getFullName()), a == null ? null : a.getAgencyName(),
                a == null ? null : a.getEmail(), a == null ? null : a.getPhone(), f.role(), RecAgencyInterviewInvite.whenText(i.getScheduledAt()),
                i.getDurationMinutes(), RecAgencyInterviewInvite.howLine(detailsOf(f)), i.getInterviewer(), i.getStatus(), i.canAnswer(), i.getCandidateResponse());
    }

    private RecAgencyInterviewInvite.Details detailsOf(Found f) {
        RecAgencyInterview i = f.interview();
        return new RecAgencyInterviewInvite.Details(i.getId(), i.getInviteSequence(), null, null, null, f.candidate().getFullName(), null, f.role(),
                i.getRoundNumber(), i.getKind(), i.getScheduledAt(), i.getDurationMinutes(), i.getLocation(), i.getInterviewer());
    }

    private Found find(String token) {
        if (token == null || token.length() < 20 || token.length() > 64) throw notFound();
        RecAgencyInterview interview = interviewRepo.findByResponseToken(token).orElseThrow(this::notFound);
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(interview.getTenantId(), interview.getCandidateId()).orElseThrow(this::notFound);
        if ("ERASED".equals(candidate.getStatus()) || "DO_NOT_CONTACT".equals(candidate.getStatus())) throw notFound();
        String role = requisitionRepo.findByTenantAndId(interview.getTenantId(), interview.getRequisitionId()).map(RecAgencyRequisition::getTitle).orElse(null);
        RecAgencyProfile agency = profileRepo.findByTenantId(interview.getTenantId()).orElse(null);
        return new Found(interview, candidate, role, agency);
    }

    private HandyFlowException notFound() {
        return new HandyFlowException("This link is not valid any more", HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private record Found(RecAgencyInterview interview, RecAgencyCandidate candidate, String role, RecAgencyProfile agency) {}
}
