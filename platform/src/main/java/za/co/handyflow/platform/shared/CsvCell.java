package za.co.handyflow.platform.shared;

/** One value in a CSV file. A spreadsheet must not run what somebody typed into a name, so what looks like a formula gets a quote in front. */
public final class CsvCell {

    private CsvCell() {}

    public static String of(String v) {
        if (v == null) return "";
        String s = !v.isEmpty() && "=+@\t\r".indexOf(v.charAt(0)) >= 0 || v.startsWith("-") && !v.matches("-[\\d.,]+") ? "'" + v : v;
        return s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") ? '"' + s.replace("\"", "\"\"") + '"' : s;
    }

    public static String line(java.util.List<String> values) {
        return String.join(",", values.stream().map(CsvCell::of).toList()) + "\r\n";
    }
}
