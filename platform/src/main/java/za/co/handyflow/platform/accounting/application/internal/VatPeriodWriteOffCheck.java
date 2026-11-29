package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accounting.domain.repository.AccVatPeriodRepository;
import za.co.handyflow.platform.invoicing.WriteOffPeriodCheck;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;

/** A write-off can be undone only while the VAT period it fell in is still open. No period for that day means nothing has been declared. */
@Component
@RequiredArgsConstructor
class VatPeriodWriteOffCheck implements WriteOffPeriodCheck {
    private final AccVatPeriodRepository periods;

    @Override
    public boolean vatPeriodOpen(TenantId tenantId, LocalDate day) {
        return periods.findAll(tenantId).stream()
                .filter(p -> p.getPeriodStart() != null && p.getPeriodEnd() != null && !day.isBefore(p.getPeriodStart()) && !day.isAfter(p.getPeriodEnd()))
                .allMatch(p -> "OPEN".equals(p.getStatus()));
    }
}
