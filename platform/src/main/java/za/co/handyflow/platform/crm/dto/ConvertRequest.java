package za.co.handyflow.platform.crm.dto;

/** The reason is only needed when the lead looks like an existing customer. It is kept in the audit log. */
public record ConvertRequest(String overrideReason) {}
