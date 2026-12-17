package za.co.handyflow.platform.pos.domain.model;

import java.util.Set;

/** A2: the states of a sale's invoice link. Pure. Public only so the sale entity can use the names. */
public final class PosInvoiceLinkRules {
    private PosInvoiceLinkRules() {}

    public static final String NONE = "NONE", CLAIMED = "CLAIMED", CREATED = "CREATED", FAILED = "FAILED", NOT_LINKED = "NOT_LINKED";
    private static final Set<String> STATES = Set.of(NONE, CLAIMED, CREATED, FAILED, NOT_LINKED);

    public static boolean isState(String s) { return s != null && STATES.contains(s); }

    /**
     * Whether a link may move from one state to the next. A missing state (an old sale) counts as NONE.
     * CREATED is final: an invoice that exists is never replaced or made again.
     * FAILED may be claimed again (a retry). NOT_LINKED means an invoice was made but could not be tied back, so it
     * is never claimed again either; a person must look at it.
     */
    public static boolean canMove(String from, String to) {
        String f = from == null ? NONE : from;
        if (!isState(f) || !isState(to)) return false;
        return switch (f) {
            case NONE -> CLAIMED.equals(to);
            case CLAIMED -> CREATED.equals(to) || FAILED.equals(to) || NOT_LINKED.equals(to);
            case FAILED -> CLAIMED.equals(to);
            default -> false;   // CREATED and NOT_LINKED are final
        };
    }
}
