package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Clock;
import java.time.LocalDate;

/**
 * "Today" for accounting. The server's own date is whatever zone the host runs in (UTC on most hosts), which is the wrong
 * day for two hours of every South African evening and morning. Anything a person sees or a rule checks against today
 * uses the company's business date; the platform's sweeps, which run across every company, use South African time.
 */
@Component
@RequiredArgsConstructor
public class AccountingClock {

    private final BusinessCalendar calendar;
    private final Clock clock;

    /** Today's date for this company, in the company's own time zone. */
    public LocalDate today(TenantId tenantId) {
        return calendar.today(tenantId);
    }

    /** Today's date in South Africa, for sweeps that look across all companies at once. */
    public LocalDate platformToday() {
        return BusinessTime.today(BusinessTime.DEFAULT_ZONE, clock.instant());
    }
}
