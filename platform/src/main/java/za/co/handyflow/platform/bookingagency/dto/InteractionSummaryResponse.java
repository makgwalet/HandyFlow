package za.co.handyflow.platform.bookingagency.dto;

import java.util.Map;

/** What was handled for one client in one month (yyyy-MM, in the client's time zone). */
public record InteractionSummaryResponse(String month, int total, int totalMinutes, Map<String, Integer> byOutcome, Map<String, Integer> byChannel) {}
