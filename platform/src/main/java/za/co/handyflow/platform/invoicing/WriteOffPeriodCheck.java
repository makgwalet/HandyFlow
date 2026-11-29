package za.co.handyflow.platform.invoicing;

import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;

/**
 * Asked by invoicing before a write-off is undone: is the VAT period of that date still open? Implemented by accounting, which owns the
 * VAT periods (invoicing cannot depend on accounting, so it is a port). Without an implementation, nothing is closed.
 */
public interface WriteOffPeriodCheck {
    boolean vatPeriodOpen(TenantId tenantId, LocalDate on);
}
