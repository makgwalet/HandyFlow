package za.co.handyflow.platform.bookingagency.dto;

import java.util.UUID;

/** A client found for an agent: just enough to pick the right one. */
public record ClientLookupResponse(UUID id, String tradingName, String businessType, String contactName, String contactPhone, String answeringNumber, String status, String matchedOn) {}
