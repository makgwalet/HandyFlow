package za.co.handyflow.platform.crm;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * The one place that refuses new work for a BLOCKED customer. Quotes, invoices, recurring schedules
 * and bookings call it before creating anything. An unknown customer is not this class's business
 * (the caller's own existence check handles that), so it only refuses when the customer is found and blocked.
 */
public final class CustomerGate {
    public static final String ERROR_CODE = "CUSTOMER_BLOCKED";

    private CustomerGate() {}

    public static String message(String name) {
        return (name == null || name.isBlank() ? "This customer" : "'" + name.trim() + "'")
                + " is blocked, so no new quotes, invoices or bookings can be created for them. Unblock the customer first.";
    }

    /** Throws 409 CUSTOMER_BLOCKED when the customer is blocked. Does nothing for a null id or an unknown customer. */
    public static void requireNotBlocked(CrmFacade crm, TenantId tenantId, UUID customerId) {
        if (crm == null || customerId == null) return;
        var found = crm.findCustomerById(tenantId, customerId);
        if (found != null && found.isPresent() && found.get().isBlocked()) {
            throw new HandyFlowException(message(found.get().name()), HttpStatus.CONFLICT, ERROR_CODE);
        }
    }
}
