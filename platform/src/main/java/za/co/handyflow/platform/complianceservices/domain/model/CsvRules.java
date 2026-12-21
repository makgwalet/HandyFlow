package za.co.handyflow.platform.complianceservices.domain.model;

import java.util.List;

/** CSV text for a spreadsheet. A cell that would be read as a formula (starts with = + - @ tab or return) is made harmless, so a client named "=HYPERLINK(...)" cannot run anything. */
public final class CsvRules {
    private CsvRules() {}

    private static final java.util.regex.Pattern PLAIN_NUMBER = java.util.regex.Pattern.compile("-\\d+(\\.\\d+)?");

    public static final String BOM = "\uFEFF";

    public static String cell(String raw) {
        if (raw == null) return "";
        String s = raw.replace("\r", " ").replace("\n", " ");
        if (!s.isEmpty() && "=+-@\t".indexOf(s.charAt(0)) >= 0 && !PLAIN_NUMBER.matcher(s).matches()) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains(";")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    public static String row(List<String> cells) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) { if (i > 0) b.append(','); b.append(cell(cells.get(i))); }
        return b.append("\r\n").toString();
    }
}
