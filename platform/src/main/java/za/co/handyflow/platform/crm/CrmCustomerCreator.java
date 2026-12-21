package za.co.handyflow.platform.crm;

import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * Lets another module add a customer to CRM. Only the new customer's id comes back, so no CRM class crosses the module boundary.
 * The same checks as the CRM screen apply: a customer with the same email, or a name that looks the same, is refused
 * with a ConflictException saying so.
 */
public interface CrmCustomerCreator {

    /** Adds an ordinary customer. Name is required; email and phone may be blank. A phone number that is not in a valid format is left out. */
    UUID createCustomer(TenantId tenantId, String name, String email, String phone);
}
