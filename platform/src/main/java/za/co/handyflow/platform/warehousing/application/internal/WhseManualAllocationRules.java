package za.co.handyflow.platform.warehousing.application.internal;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure rules for choosing stock for an order line by hand. A person may pick which positions (and so which lots) fill the line, but
 * never stock that automatic allocation would refuse: not available, a blocked lot, an expired lot, a lot with less shelf life than the
 * item requires, or more than is free. The pieces must add up to exactly what the line has to ship.
 */
final class WhseManualAllocationRules {

    static final int MIN_REASON = 5;
    static final int MAX_REASON = 300;

    private WhseManualAllocationRules() {}

    /** A position a line could be filled from. {@code availableForLine} counts what the line itself holds there as free. */
    record Option(UUID inventoryId, UUID lotId, String lotNumber, LocalDate expiry, boolean lotBlocked, UUID locationId, String locationCode,
                  String status, BigDecimal availableForLine) {}

    record Piece(UUID inventoryId, BigDecimal qty) {}

    /** Null when the position can be chosen, otherwise the code saying why not (the same codes {@link #check} throws). */
    static String ineligible(Option o, LocalDate today, Integer minShelfLifeDays) {
        if (!"AVAILABLE".equals(o.status())) return "MANUAL_NOT_AVAILABLE";
        if (o.lotBlocked()) return "MANUAL_LOT_BLOCKED";
        if (o.expiry() != null && o.expiry().isBefore(today)) return "MANUAL_LOT_EXPIRED";
        if (!WhseLotRules.sellable(o.expiry(), today, minShelfLifeDays)) return "MANUAL_SHELF_LIFE";
        if (o.availableForLine() == null || o.availableForLine().signum() <= 0) return "MANUAL_INSUFFICIENT";
        return null;
    }

    static String describe(String code) {
        return switch (code) {
            case "MANUAL_NOT_AVAILABLE" -> "is not in AVAILABLE status";
            case "MANUAL_LOT_BLOCKED" -> "is in a blocked lot";
            case "MANUAL_LOT_EXPIRED" -> "is in an expired lot";
            case "MANUAL_SHELF_LIFE" -> "is in a lot with less shelf life left than the item requires";
            case "MANUAL_INSUFFICIENT" -> "has nothing free";
            default -> "cannot be used";
        };
    }

    /** Throws when the pieces cannot fill a line that must ship {@code required}. */
    static void check(List<Piece> pieces, BigDecimal required, Map<UUID, Option> options, LocalDate today, Integer minShelfLifeDays) {
        if (pieces == null || pieces.isEmpty()) throw bad("Choose at least one position.", "MANUAL_EMPTY");
        Set<UUID> seen = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Piece p : pieces) {
            if (p.inventoryId() == null) throw bad("A piece has no position.", "MANUAL_UNKNOWN_POSITION");
            if (p.qty() == null || p.qty().signum() <= 0) throw bad("Each quantity must be more than zero.", "MANUAL_QTY");
            if (p.qty().stripTrailingZeros().scale() > 3) throw bad("A quantity can have at most 3 decimals.", "MANUAL_QTY");
            if (!seen.add(p.inventoryId())) throw bad("A position can be chosen only once; put its whole quantity in one piece.", "MANUAL_DUPLICATE");
            Option o = options.get(p.inventoryId());
            if (o == null) throw bad("One of the positions is not stock of this item for this client.", "MANUAL_UNKNOWN_POSITION");
            String why = ineligible(o, today, minShelfLifeDays);
            if (why != null) throw bad("Position " + o.locationCode() + (o.lotNumber() == null ? "" : " lot " + o.lotNumber()) + " " + describe(why) + ".", why);
            if (p.qty().compareTo(o.availableForLine()) > 0) {
                throw bad("Position " + o.locationCode() + (o.lotNumber() == null ? "" : " lot " + o.lotNumber()) + " has only "
                        + o.availableForLine().stripTrailingZeros().toPlainString() + " free.", "MANUAL_INSUFFICIENT");
            }
            total = total.add(p.qty());
        }
        if (total.compareTo(required) != 0) {
            throw bad("The pieces add up to " + total.stripTrailingZeros().toPlainString() + " but the line must ship "
                    + required.stripTrailingZeros().toPlainString() + ".", "MANUAL_TOTAL");
        }
    }

    static void checkReason(String reason) {
        if (reason == null || reason.trim().length() < MIN_REASON) throw bad("Give a reason (at least " + MIN_REASON + " characters).", "MANUAL_REASON");
        if (reason.trim().length() > MAX_REASON) throw bad("The reason can be at most " + MAX_REASON + " characters.", "MANUAL_REASON");
    }

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }
}
