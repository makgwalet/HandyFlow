package za.co.handyflow.platform.crm.application.internal;

import java.util.UUID;

/**
 * Where a CRM notification sends the person. Pure.
 *
 * The web app has one CRM route, {@code /customers/:section}, and no {@code /crm/...} routes: the old links fell through to
 * the dashboard. A customer has no page of its own, so the link opens the Customers section with that customer's record
 * open ({@code ?open=<id>}). The email channel puts the site address in front of the same path.
 */
public final class CrmLinks {
    private CrmLinks() {}

    /** The Customers list with this customer's record open. */
    public static String customer(UUID customerId) {
        return "/customers/customers?open=" + customerId;
    }

    /** A CRM section by its route id, for example "tasks" or "dashboard". */
    public static String section(String sectionId) {
        return "/customers/" + sectionId;
    }
}
