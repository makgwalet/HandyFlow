package za.co.handyflow.platform.insurancebrokerage.dto;

/** Moves a checklist item to a new status. Say where the evidence is kept when receiving, and why when waiving. */
public record InsBrokOnboardingStatusRequest(String status, String evidenceReference, String reason) {}
