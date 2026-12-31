package za.co.handyflow.platform.billing.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The one place the web gets a module's name, icon, category and description from.
 *
 * @param icon      name of a lucide icon @param colour a colour family of the theme
 * @param trialDays length of a first trial, from the one trial setting
 * @param kind      SOLD, CORE (free) or SERVICE (every company has it) @param audience BUSINESS or CLIENTS @param atSignup offered on the sign-up page
 * @param free      a sold module that costs nothing on purpose; a price of 0 without this means that no price was decided
 */
public record ModuleCatalogueResponse(
        UUID id,
        String key,
        String name,
        String description,
        BigDecimal monthlyPrice,
        String currency,
        String icon,
        String category,
        int sortOrder,
        int trialDays,
        String shortName,
        String summary,
        String colour,
        String kind,
        String audience,
        boolean atSignup,
        boolean free
) {}
