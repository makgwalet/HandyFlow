package za.co.handyflow.platform.shared;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds South African identity numbers in a text: 13 digits with a possible birthday and the right last digit. A barcode of 13 digits does not count. */
public final class SaIdNumber {

    private static final Pattern THIRTEEN = Pattern.compile("(?<![\\d.])\\d{6}[ ]?\\d{4}[ ]?\\d{3}(?![\\d.]\\d|\\d)");

    private SaIdNumber() {}

    public static boolean is(String text) {
        String d = text == null ? "" : text.replace(" ", "");
        if (!d.matches("\\d{13}")) return false;
        int month = Integer.parseInt(d.substring(2, 4)), day = Integer.parseInt(d.substring(4, 6)), sum = 0;
        if (month < 1 || month > 12 || day < 1 || day > 31 || d.charAt(10) > '2') return false;
        for (int i = 0; i < 13; i++) {
            int n = d.charAt(12 - i) - '0';
            if (i % 2 == 1) { n *= 2; if (n > 9) n -= 9; }
            sum += n;
        }
        return sum % 10 == 0;
    }

    public static String replaceIn(String text, String with) {
        if (text == null || text.length() < 13) return text;
        Matcher m = THIRTEEN.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(is(m.group()) ? with : m.group()));
        return m.appendTail(out).toString();
    }
}
