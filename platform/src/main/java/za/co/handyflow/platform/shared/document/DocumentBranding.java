package za.co.handyflow.platform.shared.document;

import java.util.Base64;
import java.util.Locale;
import java.util.Map;

/**
 * How a tenant's name, colour and logo appear on a generated document.
 *
 * <p>Only the curated brand colours a tenant can already pick under Settings are supported, so a
 * document can never carry an unreadable colour. The accent is always a validated {@code #RRGGBB}
 * value, which is why {@link #css()} can be written straight into a template's style block.
 * The logo is accepted only as a PNG, JPEG or GIF data URI whose bytes really are that image, and
 * is never fetched from a URL, so a template can't be turned into a server-side request.
 */
public record DocumentBranding(String companyName, String accent, String accentSoft,
                               String logoDataUri, String footerLine, boolean poweredBy) {

    /** Mirrors {@code UiBrandColor}; kept as names so {@code shared} does not depend on {@code identity}. */
    private static final Map<String, String> PALETTE = Map.of(
            "NAVY", "#1B3A6B",
            "OCEAN", "#0F5E9C",
            "TEAL", "#0D9488",
            "VIOLET", "#6D28D9",
            "EMERALD", "#047857",
            "CHARCOAL", "#374151");

    static final String DEFAULT_COLOR = "NAVY";
    private static final int MAX_LOGO_BYTES = 2_000_000;

    public static DocumentBranding of(String companyName, String brandColorName, String logoUrl,
                                      String footerLine, boolean poweredBy) {
        String key = brandColorName == null ? DEFAULT_COLOR : brandColorName.trim().toUpperCase(Locale.ROOT);
        String accent = PALETTE.getOrDefault(key, PALETTE.get(DEFAULT_COLOR));
        return new DocumentBranding(
                companyName == null || companyName.isBlank() ? "Company" : companyName.trim(),
                accent, tint(accent, 0.92), safeLogo(logoUrl),
                footerLine == null ? "" : footerLine.trim(), poweredBy);
    }

    public boolean hasLogo() { return logoDataUri != null; }

    /** Style rules for the accent colour. Values are validated hex, never tenant text. */
    public String css() {
        return ".accent-text{color:" + accent + ";}"
                + ".accent-bg{background:" + accent + ";color:#FFFFFF;}"
                + ".accent-soft{background:" + accentSoft + ";}"
                + ".accent-line{border-color:" + accent + ";}"
                + ".pay td.accent-line{border-left-color:" + accent + ";}";
    }

    /** The data URI if it is a genuine PNG, JPEG or GIF of reasonable size, otherwise null. */
    static String safeLogo(String logoUrl) {
        if (logoUrl == null || !logoUrl.startsWith("data:image/")) return null;
        int comma = logoUrl.indexOf(',');
        if (comma < 0 || !logoUrl.substring(0, comma).endsWith(";base64")) return null;
        byte[] bytes;
        try {
            bytes = Base64.getMimeDecoder().decode(logoUrl.substring(comma + 1));
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (bytes.length < 8 || bytes.length > MAX_LOGO_BYTES) return null;
        String mime;
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') mime = "image/png";
        else if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) mime = "image/jpeg";
        else if (bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == '8') mime = "image/gif";
        else return null;   // SVG and anything else: fall back to the company name
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    /** Mixes a #RRGGBB colour with white; amount 0.92 gives a very light tint of the colour. */
    static String tint(String hex, double amount) {
        int r = Integer.parseInt(hex.substring(1, 3), 16);
        int g = Integer.parseInt(hex.substring(3, 5), 16);
        int b = Integer.parseInt(hex.substring(5, 7), 16);
        return String.format("#%02X%02X%02X",
                mix(r, amount), mix(g, amount), mix(b, amount));
    }

    private static int mix(int c, double amount) {
        return (int) Math.round(c + (255 - c) * amount);
    }
}
