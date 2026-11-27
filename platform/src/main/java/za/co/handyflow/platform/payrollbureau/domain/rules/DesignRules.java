package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.util.regex.Pattern;

/**
 * A client's look for payslips and tax certificate copies. It changes how a document looks and which optional sections print.
 * It never changes an amount, and the payslip's earnings, deductions and net pay always print.
 */
public final class DesignRules {
    private DesignRules() {}

    public static final String A4 = "A4";
    public static final String A5 = "A5";
    public static final String NORMAL = "NORMAL";
    public static final String LARGE = "LARGE";
    public static final String DEFAULT_ACCENT = "#1F3A5F";
    public static final int FOOTER_MAX = 200;
    /** Contrast the accent needs against white, because it is used for headings on a white page. */
    public static final double MIN_CONTRAST = 4.5;

    private static final Pattern HEX = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    public record Design(String accent, String paper, String fontSize, String footer, boolean employerContributions,
                         boolean leaveBalances, boolean taxReferences, boolean bankDetails) {}

    public static Design defaults() { return new Design(DEFAULT_ACCENT, A4, NORMAL, null, true, false, true, false); }

    /** Why this design cannot be saved, or null. */
    public static String problem(String accent, String paper, String fontSize, String footer) {
        if (accent == null || !HEX.matcher(accent).matches()) return "The accent colour must look like #1F3A5F.";
        if (contrastWithWhite(accent) < MIN_CONTRAST) return "That colour is too light to read on white paper. Choose a darker one.";
        if (!A4.equals(paper) && !A5.equals(paper)) return "Paper must be A4 or A5.";
        if (!NORMAL.equals(fontSize) && !LARGE.equals(fontSize)) return "Print size must be normal or large.";
        if (footer != null) {
            if (footer.trim().length() > FOOTER_MAX) return "The footer message is at most " + FOOTER_MAX + " characters.";
            for (char c : footer.toCharArray()) if (Character.isISOControl(c)) return "The footer message cannot contain line breaks or control characters.";
        }
        return null;
    }

    public static String cleanFooter(String footer) { return footer == null || footer.isBlank() ? null : footer.trim(); }

    /** WCAG contrast ratio of the colour against white. */
    public static double contrastWithWhite(String hex) {
        int r = Integer.parseInt(hex.substring(1, 3), 16), g = Integer.parseInt(hex.substring(3, 5), 16), b = Integer.parseInt(hex.substring(5, 7), 16);
        double l = 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b);
        return 1.05 / (l + 0.05);
    }

    private static double channel(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    /** Only the last four digits of an account number are printed. */
    public static String maskAccount(String account) {
        if (account == null) return null;
        String digits = account.replaceAll("\\s", "");
        if (digits.isEmpty()) return null;
        return digits.length() <= 4 ? "****" : "****" + digits.substring(digits.length() - 4);
    }

    /** Base font size in points for each print size. */
    public static float baseSize(String fontSize) { return LARGE.equals(fontSize) ? 12f : 10f; }
}
