package za.co.handyflow.platform.crm.dto;

/** status is CREATED, ATTACHED (an existing customer's record got the enquiry), DUPLICATE (the same new email arrived twice at once) or IGNORED. */
public record LeadCaptureResponse(String status) {}
