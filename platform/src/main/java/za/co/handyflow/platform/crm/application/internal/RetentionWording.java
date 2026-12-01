package za.co.handyflow.platform.crm.application.internal;

/**
 * The words of the POPIA retention emails and timeline entry. Pure. A plain delete only hides a customer, so these never tell
 * staff to "delete the record": the way to stop holding the data is the POPIA erasure on the customer, which people with that
 * permission can run, and which keeps invoices intact.
 */
final class RetentionWording {
    private RetentionWording() {}

    static final String TIMELINE_EXPIRED =
            "Retention period expired. Review required: extend retention, or erase the customer's personal details (POPIA erasure).";

    static String expiredIntro(int n) {
        return n + " customer" + (n == 1 ? "" : "s") + " " + (n == 1 ? "has" : "have")
                + " passed their POPIA data retention period and need review. Extend retention (an outstanding invoice, for example, "
                + "can make keeping the data legally necessary), or erase the personal details. Deleting a customer only hides the record; "
                + "it does not remove the data.";
    }

    static final String EXPIRED_CLOSING =
            "Open each customer's record in the CRM to mark it reviewed, extend retention or, if you have the POPIA erasure permission, erase the personal details.";
}
