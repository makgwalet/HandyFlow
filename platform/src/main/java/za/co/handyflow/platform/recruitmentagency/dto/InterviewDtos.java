package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class InterviewDtos {
    private InterviewDtos() {}

    public record BookInterviewRequest(@NotNull UUID candidateId, Integer round, @NotBlank String kind, @NotNull Instant scheduledAt,
                                       Integer durationMinutes, String location, String interviewer, boolean sendInvite) {}

    public record RescheduleInterviewRequest(@NotNull Instant scheduledAt, Integer durationMinutes, String kind, String location, String interviewer,
                                             boolean notifyCandidate) {}

    public record CriterionScore(String name, int score) {}

    /** The structured result: {@code rating} 1 to 5, {@code recommendation} STRONG_YES, YES, MAYBE or NO, and a score from 1 to 5 for each thing looked at. */
    public record InterviewResultInput(Integer rating, String recommendation, List<CriterionScore> criteria) {}

    public record FinishInterviewRequest(String notes, boolean notifyCandidate, InterviewResultInput result) {
        public FinishInterviewRequest(String notes, boolean notifyCandidate) {
            this(notes, notifyCandidate, null);
        }
    }

    public record InterviewResultView(int rating, String recommendation, List<CriterionScore> criteria, BigDecimal criteriaAverage,
                                      Instant recordedAt, String recordedBy) {}

    public record InterviewResponse(UUID id, UUID requisitionId, String roleTitle, UUID candidateId, String candidateName, int round,
                                    String kind, Instant scheduledAt, int durationMinutes, String location, String interviewer,
                                    String status, String outcomeNotes, String bookedBy, boolean candidateHasEmail,
                                    Instant inviteSentAt, Instant reminderSentAt, boolean candidateHasPhone, Instant smsSentAt,
                                    String candidateResponse, Instant candidateResponseAt, String candidateResponseNote,
                                    InterviewResultView result) {}

    /** What the candidate sees on the reply page: their own interview, never the client. */
    public record PublicInterview(String candidateFirstName, String agencyName, String agencyEmail, String agencyPhone, String roleTitle,
                                  String when, int durationMinutes, String how, String interviewer, String status, boolean canAnswer,
                                  String response) {}

    public record ReplyRequest(String answer, String note) {}

    /** The booking, plus any other interview the same person already has that overlaps it. */
    public record BookedInterview(InterviewResponse interview, List<String> clashes, String emailNote) {}

    /** What happened when the candidate was emailed: {@code sent} false comes with a plain reason in {@code note}. */
    public record InviteResult(boolean sent, String note) {}

    public record LogMessageRequest(UUID requisitionId, @NotBlank String channel, @NotBlank String direction, @NotBlank String summary, Instant occurredAt) {}

    public record MessageResponse(UUID id, UUID requisitionId, String roleTitle, String channel, String direction, String summary,
                                  Instant occurredAt, String loggedBy) {}
}
