package za.co.handyflow.platform.shared;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Whether a company is registered for VAT on a day, and its rate. Invoicing keeps the setting and answers; this interface is here so that every module that bills can ask
 * without depending on Invoicing. Nobody else stores a company's VAT status.
 */
public interface CompanyVat {

    /**
     * @param on         the company has switched its modules over to this setting. When false, a module bills as it did before, and the other values say nothing
     * @param vatNumber  the number on the company's details; null when it is not registered or has none
     */
    record Status(boolean on, boolean registered, BigDecimal ratePercent, String vatNumber) {
        public static final Status OFF = new Status(false, false, BigDecimal.ZERO, null);
    }

    /** @throws HandyFlowException VAT_NOT_KNOWN when the company is switched over, but its first setting starts after this day */
    Status at(TenantId company, LocalDate day);
}
