package za.co.handyflow.platform.insurancebrokerage.dto;

/** An item the company asks for when a client of this type is onboarded. */
public record InsBrokOnboardingTemplateRequest(String clientType, String itemName, String description, Boolean required) {}
