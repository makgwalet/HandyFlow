package za.co.handyflow.platform.desk.dto;

import java.util.List;

/**
 * portalSlug is the company's public address part for the customer portal (null when it has none).
 * ticketPrefix starts every new ticket number; exampleTicketNumber shows how the next one will look.
 * reopenWindowDays is how long after resolution a customer reply reopens the ticket; reopenSlaPolicy is RESTART or CONTINUE.
 */
public record DeskSettingsResponse(String operatingProfile, List<String> ticketTypes, String portalSlug,
                                   String ticketPrefix, String exampleTicketNumber,
                                   int reopenWindowDays, String reopenSlaPolicy) {}
