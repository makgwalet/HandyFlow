package za.co.handyflow.platform.insurancebrokerage.dto;

/** A stage or segment name the company wants to use. Kind is STAGE or SEGMENT. */
public record InsBrokLabelRequest(String kind, String name) {}
