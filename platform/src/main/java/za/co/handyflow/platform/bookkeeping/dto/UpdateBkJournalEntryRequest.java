package za.co.handyflow.platform.bookkeeping.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;

/** The new date, words and lines of a draft journal. The client and the journal number cannot be changed. */
public record UpdateBkJournalEntryRequest(
        @NotNull LocalDate entryDate, String description, String reference,
        @NotEmpty @Valid List<CreateBkJournalEntryRequest.JournalLineRequest> lines
) {}
