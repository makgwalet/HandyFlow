package za.co.handyflow.platform.pos.application.internal;

import java.util.List;

/** POS-9: CSV text for exports. Pure. Quotes values with commas, quotes or line breaks, and defuses spreadsheet formulas. */
final class PosCsv {
    private PosCsv() {}

    static String cell(Object v) {
        if (v == null) return "";
        String s = String.valueOf(v);
        // A cell that starts like a formula would be run by Excel; a leading apostrophe-style space stops that (numbers keep their minus sign).
        if (!s.isEmpty() && "=+@\t\r".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        else if (s.startsWith("-") && !s.matches("-?[0-9]+(\\.[0-9]+)?")) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    static String row(List<?> values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) { if (i > 0) sb.append(','); sb.append(cell(values.get(i))); }
        return sb.append("\r\n").toString();
    }
}
