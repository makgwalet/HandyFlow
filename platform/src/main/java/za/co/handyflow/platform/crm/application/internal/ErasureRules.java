package za.co.handyflow.platform.crm.application.internal;

/** Right to erasure: what must be true before a customer is wiped, and what the wiped record looks like. Pure, no database. */
public final class ErasureRules {
    /** What an erased customer, contact or deal is called from now on. */
    public static final String ERASED_NAME = "Erased customer";
    public static final String ERASED_CONTACT_FIRST = "Erased";
    public static final String ERASED_CONTACT_LAST = "contact";
    public static final String ERASED_DEAL = "Erased opportunity";
    public static final String ERASED_NOTE = "Erased";

    private ErasureRules() {}

    /** The person must type the customer's current name, so a stray click cannot wipe a record. Case and surrounding spaces do not matter. */
    public static boolean confirms(String currentName, String typed) {
        return currentName != null && typed != null && !typed.isBlank() && currentName.trim().equalsIgnoreCase(typed.trim());
    }

    /**
     * Why this customer cannot be erased yet, or null. Open work still needs the customer's details; once it is settled, erase.
     */
    public static String blocker(String name, long activeBookings, long branches, long unpaidInvoices) {
        String who = "'" + (name == null ? "this customer" : name.trim()) + "'";
        if (activeBookings > 0) return "Cannot erase " + who + ": " + activeBookings + " active booking" + (activeBookings == 1 ? "" : "s") + " exist. Cancel or complete them first.";
        if (branches > 0) return "Cannot erase " + who + ": " + branches + " branch" + (branches == 1 ? "" : "es") + " sit under it. Move or erase them first.";
        if (unpaidInvoices > 0) return "Cannot erase " + who + ": " + unpaidInvoices + " unpaid invoice" + (unpaidInvoices == 1 ? "" : "s") + " exist. Settle or void them first.";
        return null;
    }
}
