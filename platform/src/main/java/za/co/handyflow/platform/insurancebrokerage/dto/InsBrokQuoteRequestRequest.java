package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

/** Asks for quotes for a client: the type of cover and what is to be insured, in a few words. */
public record InsBrokQuoteRequestRequest(UUID clientId, String lineOfBusiness, String description) {}
