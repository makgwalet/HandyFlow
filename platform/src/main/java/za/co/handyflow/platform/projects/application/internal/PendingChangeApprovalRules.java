package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;

/** What the "change orders waiting for you" list shows. Pure, so it can be tested without Spring. */
public final class PendingChangeApprovalRules {
    private PendingChangeApprovalRules() {}

    /** The client price is shown only to people who may see money; everyone else gets null. */
    public static BigDecimal visiblePrice(BigDecimal price, boolean mayViewCost) { return mayViewCost ? price : null; }

    /** True when the person submitted it themselves: the company's self-approval rule may stop them approving it. */
    public static boolean submittedByYou(java.util.UUID submittedBy, java.util.UUID me) { return submittedBy != null && submittedBy.equals(me); }
}
