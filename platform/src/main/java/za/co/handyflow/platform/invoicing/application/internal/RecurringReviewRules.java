package za.co.handyflow.platform.invoicing.application.internal;

/** A recurring schedule can leave each invoice as a draft for a person to check before it is issued. Pure: the decision and the words. */
public final class RecurringReviewRules {
    private RecurringReviewRules() {}

    /**
     * Whether the invoice a schedule makes is left as a draft. Variable-hours contracts already wait for a person to log the hours and
     * issue, so the option does not apply to them.
     */
    public static boolean leaveAsDraft(boolean reviewBeforeIssue, boolean variableHours) {
        return reviewBeforeIssue && !variableHours;
    }

    public static String readyTitle(String scheduleTitle) { return "Recurring invoice ready to review: " + scheduleTitle; }

    public static String readyMessage(String scheduleTitle, String invoiceNumber) {
        return "Schedule \"" + scheduleTitle + "\" made draft invoice " + invoiceNumber + ". Check it, then issue it and email it to the customer. "
                + "It has not been issued or sent.";
    }
}
