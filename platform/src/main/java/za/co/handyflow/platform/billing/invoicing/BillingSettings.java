package za.co.handyflow.platform.billing.invoicing;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Switches and terms of the billing engine (docs/billing/BILLING_ENGINE.md).
 *
 * @param autoSend   handyflow.billing.auto-send: false = invoices are made as drafts and staff send them; true = sent as soon as they are made
 * @param overdueOn  handyflow.billing.overdue-enforce: false = the daily job only reports who is overdue; true = it moves them to PAST_DUE
 * @param dueDays    handyflow.billing.due-days: days to pay, counted from the day an invoice is sent
 */
@Component
public record BillingSettings(@Value("${handyflow.billing.auto-send:false}") boolean autoSend,
                              @Value("${handyflow.billing.overdue-enforce:false}") boolean overdueOn,
                              @Value("${handyflow.billing.due-days:30}") int dueDays) {
    public BillingSettings {
        if (dueDays < 1 || dueDays > 90) throw new IllegalArgumentException("handyflow.billing.due-days must be 1 to 90, not " + dueDays);
    }
}
