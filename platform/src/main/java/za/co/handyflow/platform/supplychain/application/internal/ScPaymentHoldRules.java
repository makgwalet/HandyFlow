package za.co.handyflow.platform.supplychain.application.internal;

/** SC-3: when a payment to a supplier must wait. Pure. Null means pay. */
public final class ScPaymentHoldRules {
    private ScPaymentHoldRules() {}

    public static String digits(String account) {
        return account == null ? "" : account.replaceAll("[^0-9A-Za-z]", "").toLowerCase();
    }

    /** Last four characters behind stars, or empty when there is nothing to show. */
    public static String mask(String account) {
        String d = account == null ? "" : account.replaceAll("\\s", "");
        if (d.isEmpty()) return account;
        return d.length() <= 4 ? "****" : "****" + d.substring(d.length() - 4);
    }

    /**
     * @param pendingChange a bank change for this supplier is waiting for verification
     * @param verifiedAccount the account on the verified supplier record (may be blank when none was captured)
     * @param payingAccount the account AP is about to pay
     */
    public static String problem(boolean pendingChange, String verifiedAccount, String payingAccount) {
        if (pendingChange) return "a bank detail change is waiting to be verified";
        String v = digits(verifiedAccount), p = digits(payingAccount);
        if (!v.isEmpty() && !p.isEmpty() && !v.equals(p)) return "the account being paid is not the verified account on the supplier record";
        return null;
    }
}
