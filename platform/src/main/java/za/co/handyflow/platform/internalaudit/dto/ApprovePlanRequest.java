package za.co.handyflow.platform.internalaudit.dto;

import jakarta.validation.constraints.Size;

/** Optional body when approving an annual plan. reason is only needed to approve a plan you created yourself (one-person teams). */
public record ApprovePlanRequest(@Size(max = 300) String reason) {}
