package za.co.handyflow.platform.billing.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** @param shortName, summary, icon, colour for the menu, also when the module is no longer sold and so not in the public catalogue */
public record TenantModuleResponse(
        UUID id,
        String moduleKey,
        String moduleName,
        String description,
        BigDecimal monthlyPrice,
        String status,
        Instant trialEndsAt,
        Instant activatedAt,
        boolean accessible,
        String shortName,
        String summary,
        String icon,
        String colour
) {}
