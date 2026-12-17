package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.UUID;

/** Rules for the offline price list (O3), with no database or framework. */
final class PosOfflineSnapshotRules {

    /** A size cap so one download stays small enough for a till. A business with more sellable items is told so, not given a part list. */
    static final int MAX_ITEMS = 5000;

    private PosOfflineSnapshotRules() {}

    /** A line a till can sell offline: a catalogue item with a price above zero. Anything else is left out and counted. */
    static boolean sellable(UUID catalogueItemId, BigDecimal sellingPrice) {
        return catalogueItemId != null && sellingPrice != null && sellingPrice.signum() > 0;
    }

    /** One line of what a till needs to know, for the version stamp. */
    record Line(UUID catalogueItemId, String itemName, String sku, String barcode, BigDecimal sellingPrice, BigDecimal vatRate, String taxClass) {}

    /**
     * A short stamp of the price list: the same list always gives the same stamp, and any change to a price, rate, class, name, code or the
     * VAT-inclusive setting gives a different one. Stock quantities are left out, so a sale does not change the stamp. Lines are put in a fixed order.
     */
    static String version(List<Line> lines, boolean pricesIncludeVat) {
        StringBuilder sb = new StringBuilder(pricesIncludeVat ? "I|" : "E|");
        lines.stream().sorted(java.util.Comparator.comparing((Line l) -> l.catalogueItemId().toString())).forEach(l ->
                sb.append(l.catalogueItemId()).append('\u001f').append(nz(l.itemName())).append('\u001f').append(nz(l.sku())).append('\u001f')
                  .append(nz(l.barcode())).append('\u001f').append(num(l.sellingPrice())).append('\u001f').append(num(l.vatRate())).append('\u001f')
                  .append(nz(l.taxClass())).append('\n'));
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) hex.append(String.format("%02x", d[i]));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String nz(String s) { return s == null ? "" : s; }
    private static String num(BigDecimal n) { return n == null ? "" : n.stripTrailingZeros().toPlainString(); }
}
