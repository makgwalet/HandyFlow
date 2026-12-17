package za.co.handyflow.platform.pos.application.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.shared.BusinessException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Rebuilds a held offline sale from what the log kept of it, so a manager can post it (O9). Pure: no database, no clock.
 *
 * <p>Only a plain cash sale of items can be rebuilt, because that is all the log ever keeps (never a customer, split, card or reference).
 * Anything unreadable or odd is refused in words rather than guessed at: a sale is only posted exactly as the till made it.
 */
final class PosOfflinePostRules {
    private PosOfflinePostRules() {}

    static final int MAX_LINES = 200;

    /** The sale as the till made it. Prices are the till's, not today's: that is what the customer was charged. */
    static ProcessSaleRequest rebuild(ObjectMapper mapper, String payload, String key, String localNumber) {
        if (payload == null || payload.isBlank()) throw new BusinessException("Nothing was kept of this sale, so it cannot be posted. Enter it by hand.");
        JsonNode root;
        try { root = mapper.readTree(payload); } catch (Exception e) { throw new BusinessException("What was kept of this sale cannot be read. Enter it by hand."); }
        if (root == null || !root.isObject()) throw new BusinessException("What was kept of this sale cannot be read. Enter it by hand.");
        String method = root.path("paymentMethod").asText("");
        if (!"CASH".equals(method)) throw new BusinessException("Only a cash sale can be posted from here.");
        JsonNode arr = root.path("items");
        if (!arr.isArray() || arr.isEmpty()) throw new BusinessException("This sale has no items, so it cannot be posted.");
        if (arr.size() > MAX_LINES) throw new BusinessException("This sale has too many lines to post from here.");

        List<ProcessSaleRequest.SaleLineItem> items = new ArrayList<>();
        for (JsonNode n : arr) {
            BigDecimal qty = dec(n.get("qty")), price = dec(n.get("unitPrice")), disc = n.hasNonNull("discountPct") ? dec(n.get("discountPct")) : BigDecimal.ZERO;
            if (qty == null || qty.signum() <= 0) throw new BusinessException("A line of this sale has no valid quantity.");
            if (price == null || price.signum() < 0) throw new BusinessException("A line of this sale has no valid price.");
            if (disc == null || disc.signum() < 0 || disc.compareTo(BigDecimal.valueOf(100)) > 0) throw new BusinessException("A line of this sale has an invalid discount.");
            UUID cat = null;
            if (n.hasNonNull("catalogueItemId")) {
                try { cat = UUID.fromString(n.get("catalogueItemId").asText()); } catch (IllegalArgumentException e) { throw new BusinessException("A line of this sale has an invalid item."); }
            }
            String name = n.path("itemName").asText("");
            if (cat == null && name.isBlank()) throw new BusinessException("A line of this sale has no item.");
            items.add(new ProcessSaleRequest.SaleLineItem(cat, name.isBlank() ? null : name, qty, price, disc));
        }
        BigDecimal tendered = root.hasNonNull("amountTendered") ? dec(root.get("amountTendered")) : null;
        String note = "Offline sale " + (localNumber == null ? "" : localNumber) + " posted by a manager";
        return new ProcessSaleRequest(null, null, items, "CASH", tendered, null, null, null, null, note, key);
    }

    private static BigDecimal dec(JsonNode n) {
        if (n == null || n.isNull() || !n.isNumber() && !n.isTextual()) return null;
        try { return new BigDecimal(n.asText().trim()); } catch (NumberFormatException e) { return null; }
    }
}
