package za.co.handyflow.platform.ap.dto;

/** @param reason at least 5 characters; kept on the bill and in the reversal journal */
public record CancelBillRequest(String reason) {}
