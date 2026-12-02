package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Customer satisfaction ratings. */
public final class DeskCsatDtos {
    private DeskCsatDtos() {}

    public record RatingRequest(Integer rating, @Size(max = 1000) String comment) {}

    /** What the customer sees: their rating if they gave one, and whether the ticket can be rated now. */
    public record PortalRating(Integer rating, String comment, boolean canRate) {}

    /** What staff see on a ticket. */
    public record TicketRating(Integer rating, String comment, Instant ratedAt) {}

    /** Last 30 days, over the tickets the signed-in person can see. distribution[0] is the count of 1-star ratings, [4] of 5-star. */
    public record CsatSummary(Double average, Integer percentSatisfied, long responses, long resolvedTickets, long[] distribution) {}

    /** Body of a message handed over by the mail provider. */
    public record InboundEmail(String from, String fromName, String to, String subject, String text, String messageId,
                               String autoSubmitted, String precedence) {}

    public record InboundResult(String outcome) {}
}
