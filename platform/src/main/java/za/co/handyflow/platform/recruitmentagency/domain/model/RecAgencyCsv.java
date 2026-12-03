package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.math.BigDecimal;
import java.util.List;

/** Writes CSV a spreadsheet can open safely: quotes where needed, and no cell that Excel would run as a formula. */
public final class RecAgencyCsv {
    private RecAgencyCsv() {}

    /** Excel and Sheets read a cell starting with = + - @ (or a tab or return) as a formula, so such text gets a leading apostrophe. */
    public static String cell(String value) {
        if (value == null) return "";
        String v = value.replace("\r", " ").replace("\n", " ");
        if (!v.isEmpty() && "=+-@\t".indexOf(v.charAt(0)) >= 0) v = "'" + v;
        if (v.contains(",") || v.contains("\"")) v = "\"" + v.replace("\"", "\"\"") + "\"";
        return v;
    }

    public static String row(List<String> cells) {
        return String.join(",", cells.stream().map(RecAgencyCsv::cell).toList());
    }

    /** Numbers are never quoted or prefixed: plain, two decimals for money. */
    public static String number(BigDecimal n, int scale) {
        return n == null ? "" : n.setScale(scale, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
