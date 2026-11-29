package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Looks up the company's VAT treatment for {@link VatRerateRules}: the rate in force on the issue day and on the day a line was set. */
@Component
@RequiredArgsConstructor
public class VatRerate {

    private final VatSettingService vatSettings;
    private final BusinessCalendar calendar;

    /** The rate for a stored schedule or quote line when its invoice is issued on {@code issueDate}. */
    public BigDecimal rate(TenantId tenantId, BigDecimal stored, Instant lineSetAt, LocalDate issueDate) {
        var now = vatSettings.treatment(tenantId, issueDate);
        BigDecimal whenSet = null;
        if (lineSetAt != null) {
            whenSet = vatSettings.treatment(tenantId, lineSetAt.atZone(BusinessCalendar.zoneOf(calendar, tenantId)).toLocalDate()).ratePercent();
        }
        return VatRerateRules.rateAtIssue(stored, now.registered(), now.ratePercent(), whenSet);
    }

    /** The company's standard rate on {@code issueDate}, 0 when it is not registered then. */
    public BigDecimal standardRate(TenantId tenantId, LocalDate issueDate) {
        var t = vatSettings.treatment(tenantId, issueDate);
        return t.registered() ? t.ratePercent() : BigDecimal.ZERO.setScale(2);
    }

    /** A note for a person when the period supplied started under a different rate or registration from the one on the issue day; otherwise null. */
    public String reviewNote(TenantId tenantId, String documentNumber, LocalDate periodStart, LocalDate issueDate) {
        if (periodStart == null || !periodStart.isBefore(issueDate)) return null;
        var then = vatSettings.treatment(tenantId, periodStart);
        var now = vatSettings.treatment(tenantId, issueDate);
        if (!VatRerateRules.spansRateChange(then, now)) return null;
        return VatRerateRules.reviewNote(documentNumber, periodStart, issueDate, then.ratePercent(), now.ratePercent());
    }
}
