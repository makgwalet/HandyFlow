package za.co.handyflow.platform.bookingagency.dto;

import za.co.handyflow.platform.bookingagency.domain.model.RulebookRules;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One version of a client's rulebook. {@code emailed} is only filled in by "send to client": false means the client has no contact email. */
public record RulebookResponse(UUID id, UUID clientId, int version, String status, String greeting, String closing, String bookingRules,
                               List<RulebookRules.Faq> faqs, List<RulebookRules.Contact> contacts, String createdByName, Instant createdAt,
                               String updatedByName, Instant updatedAt, Instant sentAt, String sentByName, Instant decidedAt, String decidedBy,
                               String decidedVia, String decisionNote, Boolean emailed) {
    public RulebookResponse withEmailed(boolean sent) {
        return new RulebookResponse(id, clientId, version, status, greeting, closing, bookingRules, faqs, contacts, createdByName, createdAt,
                updatedByName, updatedAt, sentAt, sentByName, decidedAt, decidedBy, decidedVia, decisionNote, sent);
    }
}
