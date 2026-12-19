package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

/** Moves a quote request on. Accepting names the quote chosen; declining needs a note. */
public record InsBrokQuoteMoveRequest(String status, UUID quoteId, String note) {}
