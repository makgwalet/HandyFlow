package za.co.handyflow.platform.crm.application.internal;

/**
 * How a CSV file is written. Pure, no database.
 *
 * Two jobs beyond plain quoting: a cell a spreadsheet would run as a formula is defused (a customer
 * named {@code =HYPERLINK(...)} must not do anything when finance opens the export), and the file starts with a
 * byte-order mark so Excel reads names such as Zulu or Afrikaans ones as UTF-8.
 */
public final class CsvRules {
    /** U+FEFF written through the response's own UTF-8 writer, so the response never mixes a stream with a writer. */
    public static final char BOM = '\uFEFF';

    private CsvRules() {}

    /** First characters Excel, LibreOffice and Sheets treat as the start of a formula. */
    static boolean startsLikeFormula(String v) {
        if (v == null || v.isEmpty()) return false;
        char c = v.charAt(0);
        return c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r';
    }

    /** The cell's text with a formula start made harmless by a leading apostrophe. */
    public static String safeCell(String v) {
        if (v == null) return "";
        return startsLikeFormula(v) ? "'" + v : v;
    }

    /** One RFC 4180 field: defused, then quoted when it holds a comma, quote or line break. */
    public static String field(String v) {
        String s = safeCell(v);
        if (s.isEmpty()) return "";
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    /** One row ending in CRLF, which Excel on Windows expects. */
    public static String row(String[] fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(field(fields[i]));
        }
        return sb.append("\r\n").toString();
    }
}
