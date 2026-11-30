package za.co.handyflow.platform.catalogue;

import java.util.UUID;

/** A price list as other modules see it: enough to pick one and to show its name. */
public record PriceListSummary(UUID id, String code, String name, boolean defaultList) {}
