package za.co.handyflow.platform.catalogue.domain.model;

/** Rules for the item pickers (quotes, invoices, POS, supply chain). */
public final class SearchRules {
    private SearchRules() {}

    /** The most items a picker returns at once. A longer list is narrowed by typing. */
    public static final int PICKER_LIMIT = 200;

    /** The escape character used in the picker's LIKE queries. */
    public static final char ESCAPE = '\\';

    /** Makes what the user typed safe inside LIKE: a typed % or _ is matched as itself, not as a wildcard. */
    public static String escapeLike(String typed) {
        if (typed == null) return "";
        StringBuilder out = new StringBuilder(typed.length() + 4);
        for (char c : typed.toCharArray()) {
            if (c == ESCAPE || c == '%' || c == '_') out.append(ESCAPE);
            out.append(c);
        }
        return out.toString();
    }
}
