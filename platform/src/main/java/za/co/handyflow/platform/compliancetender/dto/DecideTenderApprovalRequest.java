package za.co.handyflow.platform.compliancetender.dto;

import jakarta.validation.constraints.Size;

/** A note with an approval (optional) or the reason for a rejection (at least 10 characters, checked by the rules). */
public record DecideTenderApprovalRequest(@Size(max = 2000) String note) {}
