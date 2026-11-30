package za.co.handyflow.platform.invoicing.application.internal;

/** The notes a new invoice or quote starts with. */
public final class DocumentDefaultsRules {
    private DocumentDefaultsRules() {}

    public static final int MAX = 2000;

    /** Trimmed, or null when blank (so the default is removed). Line endings are made plain so the PDF and the screen agree. */
    public static String clean(String s) {
        if (s == null) return null;
        String t = s.replace("\r\n", "\n").replace('\r', '\n').trim();
        return t.isEmpty() ? null : t;
    }

    /** What is wrong with the text, or null. */
    public static String problem(String label, String s) {
        String t = clean(s);
        if (t != null && t.length() > MAX) return label + " can be at most " + MAX + " characters (it is " + t.length() + ").";
        return null;
    }
}
