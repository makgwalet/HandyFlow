package za.co.handyflow.platform.ap.application;

import za.co.handyflow.platform.shared.TenantId;

import java.util.Map;

/**
 * SC-3: lets the module that owns the verified supplier record say "do not pay this supplier yet". AP asks before it releases a
 * payment batch or writes the bank file, giving each supplier name and the account number AP is about to pay. Whatever comes back
 * is a refusal reason per supplier name. An empty map means nothing is held. AP cannot depend on Supply Chain, so Supply Chain
 * implements this and Spring supplies it; with no implementation AP behaves as before.
 */
public interface SupplierPaymentHoldPort {
    Map<String, String> held(TenantId tenantId, Map<String, String> accountBySupplierName);
}
