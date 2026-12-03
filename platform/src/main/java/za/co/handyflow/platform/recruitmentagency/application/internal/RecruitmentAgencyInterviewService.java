package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateMessage;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterview;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewInvite.Kind;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewResultRules;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewRules;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyApplicationRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateMessageRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInterviewRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRequisitionRepository;
import za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Interviews booked for candidates on roles, and the log of what has been said to a candidate. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyInterviewService {

    private static final int MAX_DAYS_AHEAD = 90;

    private final RecAgencyInterviewRepository interviewRepo;
    private final RecAgencyCandidateMessageRepository messageRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyApplicationRepository applicationRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecruitmentAgencyInterviewMailService mail;
    private final RecruitmentAgencyInterviewSmsService sms;

    // ── Interviews ───────────────────────────────────────────────────────────

    @Transactional
    public BookedInterview book(TenantId tenantId, UUID requisitionId, BookInterviewRequest req, UUID userId, String userName) {
        UUID tenant = tenantId.getValue();
        RecAgencyRequisition role = findRole(tenant, requisitionId);
        RecAgencyCandidate candidate = findCandidate(tenant, req.candidateId());
        if ("ERASED".equals(candidate.getStatus()) || "DO_NOT_CONTACT".equals(candidate.getStatus())) {
            throw new IllegalStateException("This candidate cannot be contacted, so no interview can be booked");
        }
        boolean onRole = applicationRepo.existsByRequisitionIdAndCandidateId(requisitionId, req.candidateId())
                || placementRepo.existsByRequisitionIdAndCandidateId(requisitionId, req.candidateId());
        if (!onRole) throw new IllegalArgumentException("Add the candidate to this role before booking an interview");
        RecAgencyInterviewRules.checkInFuture(req.scheduledAt(), Instant.now());

        RecAgencyInterview interview = RecAgencyInterview.book(tenant, requisitionId, req.candidateId(), req.round(), req.kind(),
                req.scheduledAt(), req.durationMinutes(), req.location(), req.interviewer(), userId, userName);
        List<String> clashes = clashes(tenant, interview, null);
        interviewRepo.save(interview);
        String emailNote = req.sendInvite() ? mail.send(tenant, interview.getId(), Kind.INVITE, userId, userName).note() : null;
        return new BookedInterview(toResponse(interview, role.getTitle(), candidate), clashes, emailNote);
    }

    @Transactional
    public BookedInterview reschedule(TenantId tenantId, UUID id, RescheduleInterviewRequest req, UUID userId, String userName) {
        UUID tenant = tenantId.getValue();
        RecAgencyInterview interview = find(tenant, id);
        RecAgencyInterviewRules.checkInFuture(req.scheduledAt(), Instant.now());
        interview.reschedule(req.scheduledAt(), req.durationMinutes(), req.kind(), req.location(), req.interviewer());
        List<String> clashes = clashes(tenant, interview, interview.getId());
        interviewRepo.save(interview);
        String emailNote = null;
        if (req.notifyCandidate()) {
            emailNote = mail.send(tenant, interview.getId(), interview.wasInvited() ? Kind.UPDATE : Kind.INVITE, userId, userName).note();
        }
        return new BookedInterview(toResponse(interview), clashes, emailNote);
    }

    public InterviewResponse finish(TenantId tenantId, UUID id, String status, String notes, boolean notifyCandidate, UUID userId, String userName) {
        return finish(tenantId, id, status, notes, notifyCandidate, null, userId, userName);
    }

    /** Closes off an interview; a result may come with it, and only when it was done. Nothing is saved if the result is not valid. */
    @Transactional
    public InterviewResponse finish(TenantId tenantId, UUID id, String status, String notes, boolean notifyCandidate, InterviewResultInput result,
                                    UUID userId, String userName) {
        RecAgencyInterview interview = find(tenantId.getValue(), id);
        RecAgencyInterviewResultRules.Clean clean = null;
        if (result != null) {
            if (!"DONE".equals(status)) throw new IllegalArgumentException("A result can only be recorded for an interview that was done");
            clean = cleanResult(result);
        }
        boolean wasInvited = interview.wasInvited();
        interview.finish(status, notes);
        if (clean != null) interview.recordResult(clean, userName);
        interviewRepo.save(interview);
        // Only someone who was told about the interview needs telling it is off.
        if (notifyCandidate && wasInvited && "CANCELLED".equals(status)) mail.send(tenantId.getValue(), id, Kind.CANCEL, userId, userName);
        return toResponse(interview);
    }

    /** Records or replaces the structured result of an interview that was done. */
    @Transactional
    public InterviewResponse recordResult(TenantId tenantId, UUID id, InterviewResultInput input, String userName) {
        RecAgencyInterview interview = find(tenantId.getValue(), id);
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenantId.getValue(), interview.getCandidateId()).orElse(null);
        if (candidate != null && "ERASED".equals(candidate.getStatus())) throw new IllegalStateException("This candidate's details have been erased");
        interview.recordResult(cleanResult(input), userName);
        interviewRepo.save(interview);
        return toResponse(interview);
    }

    private static RecAgencyInterviewResultRules.Clean cleanResult(InterviewResultInput in) {
        if (in == null) throw new IllegalArgumentException("Give the result");
        return RecAgencyInterviewResultRules.check(in.rating(), in.recommendation(),
                in.criteria() == null ? null : in.criteria().stream().map(c -> new RecAgencyInterviewResultRules.Criterion(c.name(), c.score())).toList());
    }

    /** Emails the candidate the invitation (again, if they already had one). Refuses with the reason when it cannot be sent. */
    @Transactional
    public InterviewResponse sendInvite(TenantId tenantId, UUID id, UUID userId, String userName) {
        RecAgencyInterview interview = find(tenantId.getValue(), id);
        RecAgencyInterviewRules.checkStillBooked(interview.getStatus());
        za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.InviteResult result = mail.send(tenantId.getValue(), id, Kind.INVITE, userId, userName);
        if (!result.sent()) throw new IllegalArgumentException(result.note());
        return toResponse(interview);
    }

    /** Texts the candidate the interview details and the reply link. Refuses with the reason when it cannot be sent. */
    @Transactional
    public InterviewResponse sendSms(TenantId tenantId, UUID id, UUID userId, String userName) {
        RecAgencyInterview interview = find(tenantId.getValue(), id);
        RecAgencyInterviewRules.checkStillBooked(interview.getStatus());
        za.co.handyflow.platform.recruitmentagency.dto.InterviewDtos.InviteResult result = sms.send(tenantId.getValue(), id, userId, userName);
        if (!result.sent()) throw new IllegalArgumentException(result.note());
        return toResponse(interview);
    }

    @Transactional(readOnly = true)
    public List<InterviewResponse> forRole(TenantId tenantId, UUID requisitionId) {
        findRole(tenantId.getValue(), requisitionId);
        return toResponses(tenantId.getValue(), interviewRepo.findForRequisition(tenantId.getValue(), requisitionId));
    }

    @Transactional(readOnly = true)
    public List<InterviewResponse> forCandidate(TenantId tenantId, UUID candidateId) {
        findCandidate(tenantId.getValue(), candidateId);
        return toResponses(tenantId.getValue(), interviewRepo.findForCandidate(tenantId.getValue(), candidateId));
    }

    /** Booked interviews from now to the number of days asked for, soonest first. */
    @Transactional(readOnly = true)
    public List<InterviewResponse> upcoming(TenantId tenantId, int days) {
        int d = Math.max(1, Math.min(days, MAX_DAYS_AHEAD));
        Instant now = Instant.now();
        return toResponses(tenantId.getValue(), interviewRepo.findBooked(tenantId.getValue(), now.minus(Duration.ofHours(1)), now.plus(Duration.ofDays(d))));
    }

    // ── Messages ─────────────────────────────────────────────────────────────

    @Transactional
    public MessageResponse logMessage(TenantId tenantId, UUID candidateId, LogMessageRequest req, UUID userId, String userName) {
        UUID tenant = tenantId.getValue();
        RecAgencyCandidate candidate = findCandidate(tenant, candidateId);
        if ("ERASED".equals(candidate.getStatus())) throw new IllegalStateException("This candidate's details have been erased");
        String roleTitle = null;
        if (req.requisitionId() != null) roleTitle = findRole(tenant, req.requisitionId()).getTitle();
        RecAgencyCandidateMessage m = RecAgencyCandidateMessage.log(tenant, candidateId, req.requisitionId(), req.channel(), req.direction(),
                req.summary(), req.occurredAt(), userId, userName);
        messageRepo.save(m);
        return toResponse(m, roleTitle);
    }

    @Transactional(readOnly = true)
    public List<MessageResponse> messages(TenantId tenantId, UUID candidateId) {
        UUID tenant = tenantId.getValue();
        findCandidate(tenant, candidateId);
        Map<UUID, String> titles = roleTitles(tenant);
        return messageRepo.findForCandidate(tenant, candidateId).stream()
                .map(m -> toResponse(m, m.getRequisitionId() == null ? null : titles.get(m.getRequisitionId()))).toList();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Other bookings for the same person that overlap this one, described in words. A warning, not a block. */
    private List<String> clashes(UUID tenant, RecAgencyInterview mine, UUID ignore) {
        Instant start = mine.getScheduledAt();
        Instant end = start.plus(Duration.ofMinutes(mine.getDurationMinutes()));
        List<String> out = new ArrayList<>();
        for (RecAgencyInterview other : interviewRepo.findNear(tenant, mine.getCandidateId(),
                start.minus(Duration.ofMinutes(RecAgencyInterviewRules.MAX_MINUTES)), end)) {
            if (other.getId().equals(ignore)) continue;
            Instant otherEnd = other.getScheduledAt().plus(Duration.ofMinutes(other.getDurationMinutes()));
            if (other.getScheduledAt().isBefore(end) && otherEnd.isAfter(start)) {
                String role = requisitionRepo.findByTenantAndId(tenant, other.getRequisitionId()).map(RecAgencyRequisition::getTitle).orElse("another role");
                out.add("Already has an interview for " + role + " at " + other.getScheduledAt());
            }
        }
        return out;
    }

    private List<InterviewResponse> toResponses(UUID tenant, List<RecAgencyInterview> rows) {
        if (rows.isEmpty()) return List.of();
        Map<UUID, String> titles = roleTitles(tenant);
        Map<UUID, Optional<RecAgencyCandidate>> people = new HashMap<>();
        for (RecAgencyInterview i : rows) people.computeIfAbsent(i.getCandidateId(), id -> candidateRepo.findByTenantAndId(tenant, id));
        return rows.stream().map(i -> toResponse(i, titles.getOrDefault(i.getRequisitionId(), "Role"), people.get(i.getCandidateId()).orElse(null))).toList();
    }

    private InterviewResponse toResponse(RecAgencyInterview i) {
        UUID tenant = i.getTenantId();
        String role = requisitionRepo.findByTenantAndId(tenant, i.getRequisitionId()).map(RecAgencyRequisition::getTitle).orElse("Role");
        return toResponse(i, role, candidateRepo.findByTenantAndId(tenant, i.getCandidateId()).orElse(null));
    }

    static InterviewResponse toResponse(RecAgencyInterview i, String roleTitle, RecAgencyCandidate candidate) {
        boolean hasEmail = candidate != null && candidate.getEmail() != null && !candidate.getEmail().isBlank()
                && !"ERASED".equals(candidate.getStatus()) && !"DO_NOT_CONTACT".equals(candidate.getStatus());
        boolean hasPhone = candidate != null && candidate.getPhone() != null && !candidate.getPhone().isBlank()
                && !"ERASED".equals(candidate.getStatus()) && !"DO_NOT_CONTACT".equals(candidate.getStatus());
        return new InterviewResponse(i.getId(), i.getRequisitionId(), roleTitle, i.getCandidateId(), candidate == null ? "Removed candidate" : candidate.getFullName(),
                i.getRoundNumber(), i.getKind(), i.getScheduledAt(), i.getDurationMinutes(), i.getLocation(), i.getInterviewer(), i.getStatus(),
                i.getOutcomeNotes(), i.getCreatedByName(), hasEmail, i.getInviteSentAt(), i.getReminderSentAt(),
                hasPhone, i.getSmsSentAt(), i.getCandidateResponse(), i.getCandidateResponseAt(), i.getCandidateResponseNote(), resultOf(i));
    }

    static InterviewResultView resultOf(RecAgencyInterview i) {
        if (!i.hasResult()) return null;
        var criteria = RecAgencyInterviewResultRules.decode(i.getResultCriteria());
        return new InterviewResultView(i.getResultRating(), i.getResultRecommendation(),
                criteria.stream().map(c -> new CriterionScore(c.name(), c.score())).toList(),
                RecAgencyInterviewResultRules.average(criteria), i.getResultRecordedAt(), i.getResultRecordedByName());
    }

    static MessageResponse toResponse(RecAgencyCandidateMessage m, String roleTitle) {
        return new MessageResponse(m.getId(), m.getRequisitionId(), roleTitle, m.getChannel(), m.getDirection(), m.getSummary(), m.getOccurredAt(), m.getCreatedByName());
    }

    private Map<UUID, String> roleTitles(UUID tenant) {
        Map<UUID, String> titles = new HashMap<>();
        for (RecAgencyRequisition r : requisitionRepo.findAllForTenant(tenant)) titles.put(r.getId(), r.getTitle());
        return titles;
    }

    private RecAgencyInterview find(UUID tenant, UUID id) {
        return interviewRepo.findByTenantAndId(tenant, id).orElseThrow(() -> new ResourceNotFoundException("Interview", id.toString()));
    }

    private RecAgencyRequisition findRole(UUID tenant, UUID id) {
        return requisitionRepo.findByTenantAndId(tenant, id).orElseThrow(() -> new ResourceNotFoundException("Requisition", id.toString()));
    }

    private RecAgencyCandidate findCandidate(UUID tenant, UUID id) {
        return candidateRepo.findByTenantAndId(tenant, id).orElseThrow(() -> new ResourceNotFoundException("Candidate", id.toString()));
    }
}
