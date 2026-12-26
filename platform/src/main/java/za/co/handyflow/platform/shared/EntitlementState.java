package za.co.handyflow.platform.shared;

/**
 * Where a company's account stands. The rules are the owner's of 5 November 2026 (docs/commercial/08_FINAL_DECISIONS_2026-11-05.md):
 * 7 days of full access after a failed payment, then 30 days read-only, then restricted.
 */
public enum EntitlementState {
    TRIAL(Access.FULL),
    ACTIVE(Access.FULL),
    /** A tier change is booked. The company keeps its current tier until the day it starts. */
    CHANGE_SCHEDULED(Access.FULL),
    PAST_DUE(Access.FULL),
    READ_ONLY(Access.READ_ONLY),
    RESTRICTED(Access.EXPORT_ONLY),
    /** Cancelled, with paid time left. */
    CANCELLING(Access.FULL),
    CLOSED(Access.NONE);

    /** Ordered from most to least. EXPORT_ONLY still lets a company take its data out. */
    public enum Access { FULL, READ_ONLY, EXPORT_ONLY, NONE }

    private final Access access;

    EntitlementState(Access access) { this.access = access; }

    /** What the account allows. Signing in, security and billing are not module access and stay open in every state. */
    public Access access() { return access; }
}
