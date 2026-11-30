package za.co.handyflow.platform.catalogue.domain.model;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/** Pure rules for the product sheet PDF: what picture can be printed and how attribute values read. Cost is never an input. */
public final class ProductSheetRules {
    private ProductSheetRules() {}

    public static final int MAX_IMAGE_BYTES = 3_000_000;

    /** A data URI for a genuine PNG or JPEG of sensible size, otherwise null (WebP, GIF and anything else are left out of the PDF). */
    public static String imageDataUri(byte[] b) {
        if (b == null || b.length < 8 || b.length > MAX_IMAGE_BYTES) return null;
        String mime;
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') mime = "image/png";
        else if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) mime = "image/jpeg";
        else return null;
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(b);
    }

    public record Attr(String label, String type, String value) {}
    public record AttrRow(String label, String value) {}

    /** Blank values are dropped, yes/no values read as Yes and No, and the order given is kept. */
    public static List<AttrRow> attributeRows(List<Attr> in) {
        List<AttrRow> out = new ArrayList<>();
        for (Attr a : in) {
            if (a.value() == null || a.value().isBlank()) continue;
            String v = a.value().trim();
            if ("BOOLEAN".equals(a.type())) v = "true".equals(v.toLowerCase(Locale.ROOT)) ? "Yes" : "No";
            out.add(new AttrRow(a.label(), v));
        }
        return out;
    }

    /** "12 x Bolt" style text for a package part: whole numbers without decimals. */
    public static String partText(java.math.BigDecimal quantity, String name) {
        String q = quantity == null ? "1" : quantity.stripTrailingZeros().toPlainString();
        return q + " x " + name;
    }
}
