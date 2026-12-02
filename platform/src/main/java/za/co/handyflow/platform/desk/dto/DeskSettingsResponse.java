package za.co.handyflow.platform.desk.dto;

import java.util.List;

/** portalSlug is the company's public address part for the customer portal (null when it has none). */
public record DeskSettingsResponse(String operatingProfile, List<String> ticketTypes, String portalSlug) {}
