package za.co.handyflow.platform.desk.dto;

/** What a customer gets back after a portal request: enough to follow it, nothing internal. */
public record PortalRequestReceipt(String ticketNumber, String publicToken, boolean awaitingApproval) {}
