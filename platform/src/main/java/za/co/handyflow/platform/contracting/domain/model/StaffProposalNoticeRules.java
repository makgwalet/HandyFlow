package za.co.handyflow.platform.contracting.domain.model;

import java.time.Duration;
import java.time.Instant;

/** Whether, and how, a counterparty is told that staff proposed a change to them. Pure. */
public final class StaffProposalNoticeRules {
    private StaffProposalNoticeRules() {}

    public enum Action {
        /** Nothing to send. */
        NONE,
        /** Send a new personal link (the old one cannot be read back: only its hash is stored). */
        ISSUE_LINK,
        /** They already hold a working link: tell them a proposal is waiting and to use it. */
        NOTICE_ONLY
    }

    /** At most one email per party in this time, so a run of proposals made one after another is one email, not ten. */
    public static final Duration QUIET = Duration.ofMinutes(10);

    public static Action decide(boolean hasEmail, boolean negotiationOpen, boolean contractStillNegotiable, boolean hasWorkingLink) {
        if (!hasEmail || !negotiationOpen || !contractStillNegotiable) return Action.NONE;
        return hasWorkingLink ? Action.NOTICE_ONLY : Action.ISSUE_LINK;
    }

    /** True when the last email to this party is recent enough that no further one should go. */
    public static boolean tooSoon(Instant lastSent, Instant now) {
        return lastSent != null && Duration.between(lastSent, now).compareTo(QUIET) < 0;
    }
}
