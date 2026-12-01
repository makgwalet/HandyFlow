package za.co.handyflow.platform.crm.application.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads CSV text the way spreadsheets write it. Pure, no database.
 *
 * The old reader split the file on line breaks, so an address with a new line in it (normal in an Excel export) broke
 * the row and shifted every column after it. This one follows RFC 4180: a quoted field may hold commas, doubled quotes
 * and line breaks. It also works out the separator, because South African Excel saves with a semicolon when the
 * computer's list separator is a comma used as the decimal mark, and some tools write tabs.
 */
public final class CsvParser {
    private CsvParser() {}

    /** The separator the header line uses: the most frequent of comma, semicolon and tab outside quotes; comma when none. */
    public static char detectDelimiter(String text) {
        String t = stripBom(text);
        int comma = 0, semi = 0, tab = 0;
        boolean inQ = false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '"') inQ = !inQ;
            else if (!inQ) {
                if (c == '\n' || c == '\r') break;
                if (c == ',') comma++; else if (c == ';') semi++; else if (c == '\t') tab++;
            }
        }
        if (semi > comma && semi >= tab) return ';';
        if (tab > comma && tab > semi) return '\t';
        return ',';
    }

    /** Every non-blank record, fields trimmed. The first record is normally the header. */
    public static List<String[]> parse(String text) {
        String t = stripBom(text);
        char d = detectDelimiter(t);
        List<String[]> rows = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQ = false, wasQuoted = false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (inQ) {
                if (c == '"') {
                    if (i + 1 < t.length() && t.charAt(i + 1) == '"') { sb.append('"'); i++; }
                    else inQ = false;
                } else sb.append(c);
            } else if (c == '"') {
                inQ = true; wasQuoted = true;
            } else if (c == d) {
                fields.add(sb.toString().strip()); sb.setLength(0); wasQuoted = false;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < t.length() && t.charAt(i + 1) == '\n') i++;
                endRecord(rows, fields, sb, wasQuoted);
                wasQuoted = false;
            } else sb.append(c);
        }
        endRecord(rows, fields, sb, wasQuoted);
        return rows;
    }

    private static void endRecord(List<String[]> rows, List<String> fields, StringBuilder sb, boolean wasQuoted) {
        fields.add(sb.toString().strip());
        sb.setLength(0);
        boolean blank = fields.size() == 1 && fields.get(0).isEmpty() && !wasQuoted;
        if (!blank) rows.add(fields.toArray(String[]::new));
        fields.clear();
    }

    private static String stripBom(String s) {
        return s != null && !s.isEmpty() && s.charAt(0) == '\uFEFF' ? s.substring(1) : (s == null ? "" : s);
    }
}
