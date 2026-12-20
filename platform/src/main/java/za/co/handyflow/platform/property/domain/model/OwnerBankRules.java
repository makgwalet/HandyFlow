package za.co.handyflow.platform.property.domain.model;

import java.time.Duration;
import java.time.OffsetDateTime;

/** Rules for changing where an owner is paid (PR-26): a second person approves, then a short wait before the next payout. Pure. */
public final class OwnerBankRules {
    private OwnerBankRules() {}

    public static final Duration COOLING_OFF = Duration.ofHours(24);

    /** When payouts may resume after an approved change. First-time details (nothing on file before) need no wait. */
    public static OffsetDateTime holdUntil(OffsetDateTime approvedAt, boolean hadAccountBefore) {
        return hadAccountBefore ? approvedAt.plus(COOLING_OFF) : null;
    }

    /** Null when the owner can be paid now, otherwise the reason in plain words. */
    public static String payoutProblem(boolean hasAccount, boolean changeWaiting, OffsetDateTime holdUntil, OffsetDateTime now) {
        if (changeWaiting) return "A change to this owner's bank details is waiting for approval. Approve or reject it before paying.";
        if (hasAccount && holdUntil != null && now.isBefore(holdUntil)) return "This owner's bank details were changed recently. Payouts can resume after " + holdUntil.toLocalDateTime().withNano(0).toString().replace('T', ' ') + ".";
        return null;
    }

    /** Did the person ask for anything different from what is on file? A blank account number means "keep the one on file". */
    public static boolean changed(String oldBank, String oldBranch, String oldAccount, String newBank, String newBranch, String newAccountOrNull) {
        boolean account = newAccountOrNull != null && !newAccountOrNull.isBlank() && !newAccountOrNull.trim().equals(oldAccount == null ? "" : oldAccount.trim());
        return differs(oldBank, newBank) || differs(oldBranch, newBranch) || account;
    }

    private static boolean differs(String a, String b) {
        String x = a == null ? "" : a.trim(), y = b == null ? "" : b.trim();
        return !x.equalsIgnoreCase(y);
    }
}
