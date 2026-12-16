package za.co.handyflow.platform.pos.application.internal;

/** Pure receipt helpers (no Spring, no database). */
final class PosReceiptRules {

    private PosReceiptRules() {}

    /** The first print is the original; the second and later ones are reprints numbered from 1. */
    static boolean isReprint(int printCount) { return printCount > 1; }

    static int reprintNumber(int printCount) { return Math.max(0, printCount - 1); }

    /**
     * Marks a stored receipt as a copy by adding a line straight after the opening body tag
     * (or at the very start when there is no body tag). The original is never altered in storage.
     */
    static String markReprint(String html, int printCount) {
        if (html == null || !isReprint(printCount)) return html;
        String banner = "<div style='text-align:center;font-weight:bold'>*** REPRINT " + reprintNumber(printCount) + " ***</div>";
        int body = html.indexOf("<body");
        int end = body < 0 ? -1 : html.indexOf('>', body);
        if (end < 0) return banner + html;
        return html.substring(0, end + 1) + banner + html.substring(end + 1);
    }
}
