package za.co.handyflow.platform.warehousing.application.internal;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

/** Recording how many pallets arrived on an inbound shipment (0965). Pure rules; the service applies them. */
final class WhsePalletRules {

    static final int MAX_PALLETS = 9999;

    private WhsePalletRules() {}

    /** Whole pallets, none to {@link #MAX_PALLETS}. */
    static void checkCount(Integer pallets) {
        if (pallets == null || pallets < 0) throw bad("Enter the number of pallets, zero or more.", "PALLETS_COUNT", HttpStatus.BAD_REQUEST);
        if (pallets > MAX_PALLETS) throw bad("The number of pallets can be at most " + MAX_PALLETS + ".", "PALLETS_COUNT", HttpStatus.BAD_REQUEST);
    }

    /**
     * Whether the count may be recorded or changed now. A cancelled shipment is closed. Once a pallet charge has been written for the shipment
     * the count is part of what was charged, so it is frozen: the charge never changes, and a different count would no longer match it.
     */
    static void checkChangeAllowed(String shipmentStatus, boolean alreadyCharged) {
        if ("CANCELLED".equals(shipmentStatus)) throw bad("A cancelled shipment cannot be changed.", "PALLETS_CANCELLED", HttpStatus.CONFLICT);
        if (alreadyCharged) throw bad("A pallet charge has already been written for this shipment, so the count can no longer be changed.", "PALLETS_CHARGED", HttpStatus.CONFLICT);
    }

    private static HandyFlowException bad(String message, String code, HttpStatus status) { return new HandyFlowException(message, status, code); }
}
