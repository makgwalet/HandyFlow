package za.co.handyflow.platform.clinic.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Patient credit notes (patch 1008, CLINIC-DEC-005). A credit note reduces what a patient owes on one visit: it can never take a visit's
 * patient portion below nothing, and it never changes what the scheme owes. Pure arithmetic and wording; no tax or legal wording.
 */
final class CreditNoteRules {
    private CreditNoteRules() {}

    static final int MIN_REASON = 10, MAX_REASON = 500;

    private static BigDecimal z(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** What can still be credited on a visit: its patient portion less what has been credited already, never below nothing. */
    static BigDecimal creditable(BigDecimal patientPortion, BigDecimal alreadyCredited) {
        return z(patientPortion).subtract(z(alreadyCredited)).max(BigDecimal.ZERO);
    }

    /** The amount to credit, in whole cents, or a plain refusal. */
    static BigDecimal checkAmount(BigDecimal amount, BigDecimal creditable) {
        if (amount == null) throw new IllegalArgumentException("Enter the amount to credit.");
        if (amount.signum() <= 0) throw new IllegalArgumentException("The amount must be more than zero.");
        if (amount.scale() > 2 && amount.stripTrailingZeros().scale() > 2) throw new IllegalArgumentException("Use rand and cents only.");
        BigDecimal a = amount.setScale(2, RoundingMode.UNNECESSARY);
        if (creditable.signum() == 0) throw new IllegalArgumentException("This visit has nothing left to credit.");
        if (a.compareTo(creditable) > 0) throw new IllegalArgumentException("That is more than is left to credit on this visit (R " + creditable.setScale(2, RoundingMode.HALF_UP).toPlainString() + ").");
        return a;
    }

    static String reason(String raw) {
        String t = raw == null ? "" : raw.trim();
        if (t.length() < MIN_REASON) throw new IllegalArgumentException("Give a reason of at least " + MIN_REASON + " characters");
        if (t.length() > MAX_REASON) throw new IllegalArgumentException("Keep the reason under " + MAX_REASON + " characters");
        return t;
    }

    /** "PCN-000042", so it is never mistaken for a scheme credit note (CN000042). */
    static String label(int number) { return String.format("PCN-%06d", number); }

    /** What the patient owes after credit notes: their portion less credits, less what they paid, plus what was handed back out of it; never below nothing. */
    static BigDecimal balance(BigDecimal patientPortion, BigDecimal credited, BigDecimal paid, BigDecimal handedBack) {
        BigDecimal net = z(patientPortion).subtract(z(credited)).max(BigDecimal.ZERO);
        return net.subtract(z(paid).subtract(z(handedBack))).max(BigDecimal.ZERO);
    }

    /** A visit's patient portion after its credit notes. */
    static BigDecimal net(BigDecimal patientPortion, BigDecimal credited) { return z(patientPortion).subtract(z(credited)).max(BigDecimal.ZERO); }

    // ── Second-person approval (patch 1022) ─────────────────────────────────────────────────────────────

    static final int MIN_NOTE = 10, MAX_NOTE = 500;

    /** Null when this person may decide the request; the person who asked cannot. */
    static String secondPersonProblem(java.util.UUID requester, java.util.UUID decider) {
        if (decider == null) return "Your user could not be identified, so this cannot be recorded.";
        if (decider.equals(requester)) return "A second person must decide this; you asked for it.";
        return null;
    }

    /** The reason for turning a request down, or a plain refusal. */
    static String decisionNote(String raw) {
        String t = raw == null ? "" : raw.trim();
        if (t.length() < MIN_NOTE) throw new IllegalArgumentException("Say why it is turned down, in at least " + MIN_NOTE + " characters");
        if (t.length() > MAX_NOTE) throw new IllegalArgumentException("Keep the note under " + MAX_NOTE + " characters");
        return t;
    }

    /** What can still be asked for on a visit: what can be credited, less what is already waiting for a decision. */
    static BigDecimal askable(BigDecimal patientPortion, BigDecimal alreadyCredited, BigDecimal waiting) {
        return creditable(patientPortion, z(alreadyCredited).add(z(waiting)));
    }
}
