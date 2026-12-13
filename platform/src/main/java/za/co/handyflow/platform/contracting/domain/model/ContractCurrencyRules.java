package za.co.handyflow.platform.contracting.domain.model;

import java.util.Set;

/** The currencies a contract's value may be stated in. Rand is the default; amounts in different currencies are never added together. */
public final class ContractCurrencyRules {
    private ContractCurrencyRules() {}

    public static final Set<String> ALLOWED = Set.of("ZAR", "USD", "EUR", "GBP", "BWP", "NAD", "LSL", "SZL", "MZN", "ZMW", "KES", "AUD");

    /** Blank means rand. Anything else must be one of the allowed codes (any letter case). */
    public static String check(String currency) {
        if (currency == null || currency.isBlank()) return "ZAR";
        String c = currency.trim().toUpperCase();
        if (!ALLOWED.contains(c)) throw new IllegalArgumentException("\"" + currency.trim() + "\" is not a currency this system supports. Use one of: " + String.join(", ", new java.util.TreeSet<>(ALLOWED)) + ".");
        return c;
    }
}
