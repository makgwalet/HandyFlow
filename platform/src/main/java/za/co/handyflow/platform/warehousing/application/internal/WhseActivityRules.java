package za.co.handyflow.platform.warehousing.application.internal;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure rules for activity billing (rate cards): which events can carry a price, which price is in force on a day, how an amount is
 * worked out, and what a price, a switch reason or a manual charge must look like. No price is built in: with no price in force
 * for an event on a day, {@link #priceFor} returns null and nothing is charged.
 */
final class WhseActivityRules {

    /** Events a price can be set for. PALLET_RECEIVED counts the pallets recorded on a fully received shipment (0965). */
    static final Set<String> RATED_EVENTS = Set.of("RECEIPT", "PALLET_RECEIVED", "ORDER", "ORDER_LINE", "UNIT_PICKED", "CARTON_PACKED");

    static final int MIN_TEXT = 5;
    static final int MAX_DESCRIPTION = 200;
    static final int MAX_NOTE = 300;

    private WhseActivityRules() {}

    /** One price a client has for one event, from {@code effectiveFrom} until a later one replaces it. */
    record Rate(UUID id, String eventType, BigDecimal unitPrice, LocalDate effectiveFrom) {}

    /** The price in force on {@code day}: the one with the latest start on or before it; null when none has started. */
    static Rate priceFor(List<Rate> rates, String eventType, LocalDate day) {
        Rate best = null;
        for (Rate r : rates) {
            if (!r.eventType().equals(eventType) || r.effectiveFrom().isAfter(day)) continue;
            if (best == null || r.effectiveFrom().isAfter(best.effectiveFrom())) best = r;
        }
        return best;
    }

    /** What a list of charge amounts comes to on an invoice: the sum, to two decimals. */
    static BigDecimal total(List<BigDecimal> amounts) {
        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal a : amounts) sum = sum.add(a);
        return sum.setScale(2, RoundingMode.HALF_UP);
    }

    /** Quantity times price, to four decimals, the way the database checks it. */
    static BigDecimal amount(BigDecimal quantity, BigDecimal unitPrice) {
        return quantity.multiply(unitPrice).setScale(4, RoundingMode.HALF_UP);
    }

    /** Something that happened on {@code date} that a client may be charged for. {@code quantity} is how many of the event. */
    record Event(String eventType, String sourceType, UUID sourceId, UUID clientId, LocalDate date, BigDecimal quantity) {}

    /** A charge to write: the event, the price that applied to its day, and the amount. */
    record NewCharge(Event event, Rate rate, BigDecimal amount) {}

    /**
     * The charges to write for these events. An event is skipped when its quantity is not more than zero, when the client has no price
     * in force for it on its day, or when that price is zero. Nothing is charged by default.
     */
    static List<NewCharge> plan(List<Event> events, Map<UUID, List<Rate>> ratesByClient) {
        List<NewCharge> out = new ArrayList<>();
        for (Event e : events) {
            if (e.quantity() == null || e.quantity().signum() <= 0) continue;
            Rate r = priceFor(ratesByClient.getOrDefault(e.clientId(), List.of()), e.eventType(), e.date());
            if (r == null || r.unitPrice().signum() == 0) continue;
            out.add(new NewCharge(e, r, amount(e.quantity(), r.unitPrice())));
        }
        return out;
    }

    static void checkRate(String eventType, BigDecimal unitPrice, LocalDate effectiveFrom, String note, LocalDate today) {
        if (eventType == null || !RATED_EVENTS.contains(eventType)) throw bad("Choose one of: " + String.join(", ", new java.util.TreeSet<>(RATED_EVENTS)) + ".", "ACTIVITY_EVENT");
        checkPrice(unitPrice);
        if (effectiveFrom == null) throw bad("Say when the price starts.", "ACTIVITY_DATE");
        if (effectiveFrom.isBefore(today)) throw bad("A price cannot start in the past. Days already charged keep the price they were charged.", "ACTIVITY_DATE");
        if (note != null && note.trim().length() > MAX_NOTE) throw bad("The note can be at most " + MAX_NOTE + " characters.", "ACTIVITY_NOTE");
    }

    static void checkPrice(BigDecimal unitPrice) {
        if (unitPrice == null || unitPrice.signum() < 0) throw bad("The price cannot be negative.", "ACTIVITY_PRICE");
        if (unitPrice.stripTrailingZeros().scale() > 4) throw bad("The price can have at most 4 decimals.", "ACTIVITY_PRICE");
    }

    static void checkReason(String reason) {
        if (reason == null || reason.trim().length() < MIN_TEXT) throw bad("Give a reason (at least " + MIN_TEXT + " characters).", "ACTIVITY_REASON");
    }

    static void checkManualCharge(String description, BigDecimal quantity, BigDecimal unitPrice, LocalDate eventDate, LocalDate today) {
        if (description == null || description.trim().length() < MIN_TEXT) throw bad("Describe the service (at least " + MIN_TEXT + " characters).", "ACTIVITY_DESCRIPTION");
        if (description.trim().length() > MAX_DESCRIPTION) throw bad("The description can be at most " + MAX_DESCRIPTION + " characters.", "ACTIVITY_DESCRIPTION");
        if (quantity == null || quantity.signum() <= 0) throw bad("The quantity must be more than zero.", "ACTIVITY_QUANTITY");
        if (quantity.stripTrailingZeros().scale() > 3) throw bad("The quantity can have at most 3 decimals.", "ACTIVITY_QUANTITY");
        checkPrice(unitPrice);
        if (eventDate == null) throw bad("Say which day the service was done.", "ACTIVITY_DATE");
        if (eventDate.isAfter(today)) throw bad("The service day cannot be in the future.", "ACTIVITY_DATE");
    }

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }
}
