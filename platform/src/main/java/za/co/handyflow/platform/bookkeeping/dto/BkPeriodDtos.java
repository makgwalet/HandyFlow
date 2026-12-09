package za.co.handyflow.platform.bookkeeping.dto;

import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class BkPeriodDtos {
    private BkPeriodDtos() {}

    /** Optional body for closing: say you know about open items, and why. */
    public record CloseRequest(Boolean acknowledge, @Size(max = 1000) String note) {}

    public record ReopenRequest(@Size(max = 1000) String reason) {}

    public record CloseCheck(int unreconciledBankLines, int draftJournals, int unsignedBankAccounts, int openQueries, int unreviewedReconciliations, String message) {}

    public record Event(UUID id, String event, String note, int unreconciled, int drafts, UUID doneBy, String doneByName, Instant doneAt) {}

    /** The same, across all of a client's months, so it says which month each one is about. */
    public record ClientEvent(UUID id, String event, String note, int unreconciled, int drafts, UUID doneBy, String doneByName, Instant doneAt,
                              int periodYear, int periodMonth) {}
}
