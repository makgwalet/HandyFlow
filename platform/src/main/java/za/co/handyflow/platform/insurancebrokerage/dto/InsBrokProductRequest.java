package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

/** A product an insurer offers. A name and a type of cover; nothing is priced. */
public record InsBrokProductRequest(UUID insurerId, String name, String lineOfBusiness, String notes) {}
