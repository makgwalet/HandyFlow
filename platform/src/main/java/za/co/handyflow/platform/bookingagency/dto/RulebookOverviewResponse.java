package za.co.handyflow.platform.bookingagency.dto;

import java.util.List;

/** The approved rulebook (the one agents follow), the version being worked on or waiting for the client, and the version history. */
public record RulebookOverviewResponse(RulebookResponse approved, RulebookResponse open, List<RulebookSummaryResponse> history) {}
