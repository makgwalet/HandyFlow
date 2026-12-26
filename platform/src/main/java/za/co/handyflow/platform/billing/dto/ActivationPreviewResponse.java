package za.co.handyflow.platform.billing.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** What adding a module would mean today. trialEndsAt is null when there is no trial left, so billing starts at once. */
public record ActivationPreviewResponse(String moduleKey, String moduleName, BigDecimal monthlyPrice, Instant trialEndsAt) {}
