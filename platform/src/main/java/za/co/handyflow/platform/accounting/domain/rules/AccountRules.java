package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Changing the chart of accounts (audit section 3: "edit, deactivate, see balances: not possible"). An account other
 * parts of the system look up by code (revenue 4000, VAT 2100, retained earnings 3020 and so on) must keep its code and
 * type; an account that already carries figures cannot change type, because every past report would move; an account
 * with a balance, draft journals or a bank account on it cannot be switched off. Pure.
 */
public final class AccountRules {

    public static final Set<String> TYPES = Set.of("ASSET", "LIABILITY", "EQUITY", "INCOME", "EXPENSE");
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9._-]{1,20}");
    private static final int NAME_MAX = 200;

    private AccountRules() {}

    /** What the account is now. {@code hasLines} is true when any journal line (draft, posted or reversed) is on it. */
    public record Current(boolean system, String code, String type, boolean hasLines, BigDecimal openingBalance) {}

    public static String normaliseCode(String code) { return code == null ? null : code.trim(); }

    /** Null when the code is usable: 1 to 20 letters, digits, dot, dash or underscore. */
    public static String codeProblem(String code) {
        String c = normaliseCode(code);
        if (c == null || c.isEmpty()) return "Enter the account code";
        if (!CODE.matcher(c).matches()) return "The account code is 1 to 20 letters, digits, dots, dashes or underscores, with no spaces";
        return null;
    }

    public static String nameProblem(String name) {
        if (name == null || name.isBlank()) return "Enter the account name";
        if (name.trim().length() > NAME_MAX) return "The account name can be at most " + NAME_MAX + " characters";
        return null;
    }

    /**
     * Why the account cannot be changed to this, or null.
     *
     * @param codeTakenByOther another account of this company (active or not) already has the new code
     */
    public static String editProblem(Current now, String newCode, String newName, String newType, boolean codeTakenByOther) {
        String p = codeProblem(newCode);
        if (p == null) p = nameProblem(newName);
        if (p != null) return p;
        if (newType == null || !TYPES.contains(newType)) return "The account type must be one of " + new java.util.TreeSet<>(TYPES);
        String code = normaliseCode(newCode);
        if (now.system() && !now.code().equals(code))
            return "This is a standard account that other parts of the system use by its code, so its code cannot change. You can rename it";
        if (now.system() && !now.type().equals(newType))
            return "This is a standard account, so its type cannot change";
        if (!now.code().equals(code) && codeTakenByOther) return "Account code '" + code + "' is already used by another account";
        boolean hasFigures = now.hasLines() || (now.openingBalance() != null && now.openingBalance().signum() != 0);
        if (!now.type().equals(newType) && hasFigures)
            return "This account already has journals or an opening balance, so its type cannot change. Add a new account and move the balance with a journal";
        return null;
    }

    /**
     * Why the account cannot be switched off, or null.
     *
     * @param balance debit minus credit over all posted journals plus the opening balance
     */
    public static String deactivateProblem(boolean system, boolean active, BigDecimal balance, int draftLines, boolean onBankAccount) {
        if (!active) return "This account is already switched off";
        if (system) return "This is a standard account that other parts of the system post to, so it cannot be switched off";
        if (balance != null && balance.signum() != 0)
            return "This account still has a balance of " + balance.toPlainString() + ". Move it with a journal first";
        if (draftLines > 0) return "This account is on " + draftLines + " draft journal line" + (draftLines == 1 ? "" : "s") + ". Post or discard those first";
        if (onBankAccount) return "A bank account is linked to this ledger account. Link the bank account to another account first";
        return null;
    }

    public static String activateProblem(boolean active) {
        return active ? "This account is already switched on" : null;
    }
}
