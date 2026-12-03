package za.co.handyflow.platform.recruitmentagency.dto;

import java.time.Instant;
import java.util.UUID;

public final class FeedbackDtos {
    private FeedbackDtos() {}

    /** Entered by the recruiter for something a client said (a call, an email). {@code givenByName} is the client's contact. */
    public record RecordFeedbackRequest(UUID placementId, UUID interviewId, String verdict, Integer rating, String comment, String givenByName) {}

    /** Given by the client in the portal; who it is comes from the sign-in. */
    public record PortalFeedbackRequest(String verdict, Integer rating, String comment) {}

    /** {@code verdict} is PROCEED, HOLD or REJECT; {@code source} is RECRUITER or CLIENT_PORTAL. */
    public record FeedbackResponse(UUID id, UUID placementId, UUID candidateId, UUID requisitionId, String roleTitle, UUID clientId, String clientName,
                                   UUID interviewId, String verdict, Integer rating, String comment, String givenByName, String source,
                                   String recordedByName, Instant createdAt) {}

    /** What the client sees of its own feedback in the portal. */
    public record PortalFeedback(UUID id, UUID placementId, String verdict, Integer rating, String comment, String givenByName, Instant createdAt) {}
}
