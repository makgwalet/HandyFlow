package za.co.handyflow.platform.warehousing.application.internal;

/** Small rules for labels and licence plates. Pure, no database. */
public final class WhseLabelRules {
    private WhseLabelRules() {}

    /** LP followed by ten digits: LP0000000001. Always 12 characters, so it fits a barcode and a column. */
    public static String plateNumber(long next) {
        if (next < 1 || next > 9_999_999_999L) throw new IllegalStateException("Licence plate numbers have run out.");
        return "LP" + String.format("%010d", next);
    }

    /** A plate is voided for a written reason of 5 to 300 characters. */
    public static void checkVoidReason(String reason) {
        String r = reason == null ? "" : reason.strip();
        if (r.length() < 5) throw new IllegalArgumentException("Give a reason of at least 5 characters.");
        if (r.length() > 300) throw new IllegalArgumentException("The reason can be at most 300 characters.");
    }

    public static void checkCopies(int copies) {
        if (copies < 1 || copies > WhseZpl.MAX_COPIES) throw new IllegalArgumentException("Copies must be between 1 and " + WhseZpl.MAX_COPIES + ".");
    }
}
