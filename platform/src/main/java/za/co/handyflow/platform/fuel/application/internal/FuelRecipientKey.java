package za.co.handyflow.platform.fuel.application.internal;

import java.util.Locale;
import java.util.UUID;

/** Who a dispatch counts as going to: the same vehicle, machine or customer is one recipient however its name was typed. */
public final class FuelRecipientKey {
    private FuelRecipientKey() {}

    public static String of(UUID vehicleId, UUID assetId, UUID customerId, String recipientName) {
        if (vehicleId != null) return "v:" + vehicleId;
        if (assetId != null) return "a:" + assetId;
        if (customerId != null) return "c:" + customerId;
        if (recipientName == null || recipientName.isBlank()) return "unassigned";
        return "n:" + recipientName.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
