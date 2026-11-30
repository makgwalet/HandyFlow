package za.co.handyflow.platform.catalogue.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure rules for barcode and shelf labels: which barcode type a code is, the common A4 sticker sheets, and how labels
 * fall onto pages (including starting part-way down a sheet that was already used).
 */
public final class LabelRules {
    private LabelRules() {}

    public static final int MAX_LABELS = 1000, MAX_COPIES = 100, MAX_ITEMS = 500;

    public enum Kind { EAN_13, EAN_8, CODE_128, NONE }

    /** A4 sticker sheet. Sizes and offsets are in millimetres. */
    public enum Preset {
        L7160("63.5 x 38.1 mm, 21 per sheet (3 x 7)", 3, 7, 63.5, 38.1, 15.1, 7.2, 2.5, 0),
        L7159("63.5 x 33.9 mm, 24 per sheet (3 x 8)", 3, 8, 63.5, 33.9, 12.9, 7.2, 2.5, 0),
        L7163("99.1 x 38.1 mm, 14 per sheet (2 x 7)", 2, 7, 99.1, 38.1, 15.1, 4.65, 2.5, 0),
        L7651("38.1 x 21.2 mm, 65 per sheet (5 x 13)", 5, 13, 38.1, 21.2, 10.7, 4.7, 2.5, 0),
        PLAIN_3X8("70 x 37.1 mm, 24 per sheet (3 x 8, plain paper)", 3, 8, 70, 37.125, 0, 0, 0, 0);

        public final String label;
        public final int cols, rows;
        public final double widthMm, heightMm, topMm, leftMm, gapXMm, gapYMm;

        Preset(String label, int cols, int rows, double w, double h, double top, double left, double gapX, double gapY) {
            this.label = label; this.cols = cols; this.rows = rows; this.widthMm = w; this.heightMm = h;
            this.topMm = top; this.leftMm = left; this.gapXMm = gapX; this.gapYMm = gapY;
        }

        public int perSheet() { return cols * rows; }
        public double xMm(int col) { return leftMm + col * (widthMm + gapXMm); }
        public double yMm(int row) { return topMm + row * (heightMm + gapYMm); }
    }

    /** One wanted label type and how many copies of it. */
    public record Want(int index, int copies) {}

    /** Where one label goes: a page (0-based) and a position on it (0-based, left to right then top to bottom). */
    public record Slot(int page, int position, int index) {
        public int col(Preset p) { return position % p.cols; }
        public int row(Preset p) { return position / p.cols; }
    }

    /** GS1 check digit of the digits before the last; the code is valid when the last digit equals it. */
    public static boolean validGs1(String digits) {
        if (digits == null || digits.length() < 2 || !digits.chars().allMatch(c -> c >= '0' && c <= '9')) return false;
        int sum = 0, n = digits.length();
        for (int i = n - 2, w = 3; i >= 0; i--, w = (w == 3 ? 1 : 3)) sum += (digits.charAt(i) - '0') * w;
        return (10 - sum % 10) % 10 == digits.charAt(n - 1) - '0';
    }

    /** The barcode type to print for this text; NONE when it cannot be printed as a barcode. */
    public static Kind kind(String code) {
        if (code == null) return Kind.NONE;
        String c = code.trim();
        if (c.isEmpty() || c.length() > 40) return Kind.NONE;
        if (c.length() == 13 && validGs1(c)) return Kind.EAN_13;
        if (c.length() == 8 && validGs1(c)) return Kind.EAN_8;
        for (int i = 0; i < c.length(); i++) if (c.charAt(i) < 32 || c.charAt(i) > 126) return Kind.NONE;
        return Kind.CODE_128;
    }

    /** The text to encode: the item's barcode when it can be printed, otherwise its SKU, otherwise nothing. */
    public static String codeFor(String barcode, String sku) {
        if (kind(barcode) != Kind.NONE) return barcode.trim();
        if (kind(sku) != Kind.NONE) return sku.trim();
        return null;
    }

    public static Preset preset(String id) {
        if (id == null || id.isBlank()) return Preset.L7160;
        try { return Preset.valueOf(id.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Unknown label sheet '" + id + "'."); }
    }

    public static int copies(Integer requested) {
        int c = requested == null ? 1 : requested;
        if (c < 1 || c > MAX_COPIES) throw new IllegalArgumentException("Copies must be between 1 and " + MAX_COPIES + ".");
        return c;
    }

    /** The first position to print on, 1-based as people count labels on a sheet; 1 when blank. */
    public static int startPosition(Preset p, Integer oneBased) {
        int s = oneBased == null ? 1 : oneBased;
        if (s < 1 || s > p.perSheet()) throw new IllegalArgumentException("The first label must be between 1 and " + p.perSheet() + ".");
        return s - 1;
    }

    /** Lays the wanted labels out, in order, from the starting position. */
    public static List<Slot> layout(List<Want> wants, Preset p, int startZeroBased) {
        long total = 0;
        for (Want w : wants) total += w.copies();
        if (total == 0) throw new IllegalArgumentException("Choose at least one item.");
        if (total > MAX_LABELS) throw new IllegalArgumentException("That is " + total + " labels; the most in one go is " + MAX_LABELS + ".");
        List<Slot> out = new ArrayList<>();
        int at = startZeroBased;
        for (Want w : wants) {
            for (int i = 0; i < w.copies(); i++, at++) out.add(new Slot(at / p.perSheet(), at % p.perSheet(), w.index()));
        }
        return out;
    }

    public static int pageCount(List<Slot> slots) { return slots.isEmpty() ? 0 : slots.get(slots.size() - 1).page() + 1; }
}
