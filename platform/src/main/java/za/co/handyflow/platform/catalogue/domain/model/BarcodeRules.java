package za.co.handyflow.platform.catalogue.domain.model;

import java.util.Random;

/** Pure rules for extra barcodes: what is accepted, and how in-store codes are made. */
public final class BarcodeRules {
    private BarcodeRules() {}

    public static final int MAX_EXTRA = 10, MAX_LENGTH = 40, MAX_NOTE = 60;

    /**
     * The cleaned barcode, or an error. Digits-only codes of 8, 12, 13 or 14 digits are product numbers (EAN-8, UPC-A, EAN-13,
     * GTIN-14) and must carry a correct check digit; anything else printable is kept as typed (Code 128 style).
     */
    public static String clean(String raw) {
        String c = raw == null ? "" : raw.trim();
        if (c.length() < 3) throw new IllegalArgumentException("A barcode needs at least 3 characters.");
        if (c.length() > MAX_LENGTH) throw new IllegalArgumentException("A barcode can be at most " + MAX_LENGTH + " characters.");
        for (int i = 0; i < c.length(); i++) if (c.charAt(i) < 33 || c.charAt(i) > 126) throw new IllegalArgumentException("A barcode can only use letters, digits and common symbols, without spaces.");
        boolean digits = c.chars().allMatch(ch -> ch >= '0' && ch <= '9');
        if (digits && (c.length() == 8 || c.length() == 12 || c.length() == 13 || c.length() == 14) && !LabelRules.validGs1(c))
            throw new IllegalArgumentException("That looks like a " + c.length() + "-digit product barcode, but its check digit is wrong. Check the number.");
        return c;
    }

    public static String note(String raw) {
        String n = raw == null ? "" : raw.trim();
        if (n.length() > MAX_NOTE) throw new IllegalArgumentException("The note can be at most " + MAX_NOTE + " characters.");
        return n.isEmpty() ? null : n;
    }

    /** The GS1 check digit for these digits. */
    public static char checkDigit(String digitsWithoutCheck) {
        int sum = 0;
        for (int i = digitsWithoutCheck.length() - 1, w = 3; i >= 0; i--, w = (w == 3 ? 1 : 3)) sum += (digitsWithoutCheck.charAt(i) - '0') * w;
        return (char) ('0' + (10 - sum % 10) % 10);
    }

    /** An in-store EAN-13: the 2-prefix is reserved for codes a shop makes for itself, so it never clashes with a manufacturer's. */
    public static String generate(Random random) {
        StringBuilder sb = new StringBuilder("2");
        for (int i = 0; i < 11; i++) sb.append((char) ('0' + random.nextInt(10)));
        return sb.append(checkDigit(sb.toString())).toString();
    }
}
