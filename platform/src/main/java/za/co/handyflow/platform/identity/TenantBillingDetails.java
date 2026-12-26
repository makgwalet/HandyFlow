package za.co.handyflow.platform.identity;

import java.util.UUID;

/** Who a company wants its HandyFlow invoices to go to, and what it wants printed on them. The rest of the company's details stay in Settings. */
public interface TenantBillingDetails {

    /** @param email empty: invoices go to {@code companyEmail} @param purchaseOrderNumber the company's own order number */
    record Details(String companyName, String companyEmail, String vatNumber, String contactName, String email, String phone, String purchaseOrderNumber) {}

    Details get(UUID tenantId);

    /** Changes the contact and the order number, not the company's name, address or VAT number. */
    Details update(UUID tenantId, String contactName, String email, String phone, String purchaseOrderNumber);
}
