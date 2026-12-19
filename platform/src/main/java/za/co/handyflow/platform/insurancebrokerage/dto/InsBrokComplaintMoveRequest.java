package za.co.handyflow.platform.insurancebrokerage.dto;

/** Moves a complaint on: INVESTIGATING, RESOLVED (needs an outcome note) or CLOSED. */
public record InsBrokComplaintMoveRequest(String status, String note) {}
