package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class InterviewDtos {
    private InterviewDtos() {}

    public record BookInterviewRequest(@NotNull UUID candidateId, Integer round, @NotBlank String kind, @NotNull Instant scheduledAt,
                                       Integer durationMinutes, String location, String interviewer) {}

    public record RescheduleInterviewRequest(@NotNull Instant scheduledAt, Integer durationMinutes, String kind, String location, String interviewer) {}

    public record FinishInterviewRequest(String notes) {}

    public record InterviewResponse(UUID id, UUID requisitionId, String roleTitle, UUID candidateId, String candidateName, int round,
                                    String kind, Instant scheduledAt, int durationMinutes, String location, String interviewer,
                                    String status, String outcomeNotes, String bookedBy) {}

    /** The booking, plus any other interview the same person already has that overlaps it. */
    public record BookedInterview(InterviewResponse interview, List<String> clashes) {}

    public record LogMessageRequest(UUID requisitionId, @NotBlank String channel, @NotBlank String direction, @NotBlank String summary, Instant occurredAt) {}

    public record MessageResponse(UUID id, UUID requisitionId, String roleTitle, String channel, String direction, String summary,
                                  Instant occurredAt, String loggedBy) {}
}
