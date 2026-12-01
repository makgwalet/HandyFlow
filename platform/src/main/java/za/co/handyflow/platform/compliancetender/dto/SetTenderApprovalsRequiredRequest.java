package za.co.handyflow.platform.compliancetender.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Switching approvals off for a tender needs a reason, and the change is audited. */
public record SetTenderApprovalsRequiredRequest(@NotNull Boolean required, @Size(max = 2000) String reason) {}
