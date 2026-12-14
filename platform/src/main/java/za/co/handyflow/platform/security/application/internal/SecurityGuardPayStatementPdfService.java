// security/application/internal/SecurityGuardPayStatementPdfService.java

package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.PayGuard;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.PayLine;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.PayPeriod;
import za.co.handyflow.platform.security.application.internal.documents.SecurityDocuments;
import za.co.handyflow.platform.security.domain.model.Guard;
import za.co.handyflow.platform.security.domain.model.PayrollLineItem;
import za.co.handyflow.platform.security.domain.model.PayrollPeriod;
import za.co.handyflow.platform.security.domain.repository.GuardRepository;
import za.co.handyflow.platform.security.domain.repository.PayrollLineItemRepository;
import za.co.handyflow.platform.security.domain.repository.PayrollPeriodRepository;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * A gross-pay statement for one guard over one payroll period. Deliberately NOT a payslip: this module computes gross
 * pay only (hours times grade rate, with overtime, Sunday and public-holiday premiums) and hands off to the company's
 * payroll system for PAYE, UIF and other deductions. Printing R0.00 deductions would read as "nothing was withheld",
 * which this system has no basis to say, so the document says plainly that it is not a payslip.
 *
 * <p>Shift dates are the company's business days. Guards who have since left are included, so a final statement can
 * still be printed. DRAFT periods carry a DRAFT watermark. Printed through the shared HTML renderer; see
 * {@link SecurityDocuments#payStatement}.
 */
@Service
@RequiredArgsConstructor
public class SecurityGuardPayStatementPdfService {

    private final SecurityDocumentPrinter   printer;
    private final PayrollPeriodRepository   periodRepository;
    private final PayrollLineItemRepository lineItemRepository;
    private final GuardRepository           guardRepository;
    private final BusinessCalendar          calendar;

    public byte[] payStatementPdf(TenantId tenantId, UUID periodId, UUID guardId) {
        PayrollPeriod period = periodRepository.findByTenantAndId(tenantId, periodId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollPeriod", periodId.toString()));
        Guard guard = guardRepository.findAnyById(tenantId, guardId)
                .orElseThrow(() -> new ResourceNotFoundException("Guard", guardId.toString()));
        List<PayrollLineItem> items = new ArrayList<>(lineItemRepository.findByPeriodAndGuard(periodId, guardId));
        items.sort(Comparator.comparing(PayrollLineItem::getShiftStartAt, Comparator.nullsLast(Comparator.naturalOrder())));

        ZoneId zone = calendar.zone(tenantId);
        List<PayLine> lines = new ArrayList<>();
        for (PayrollLineItem li : items) {
            String lineType = li.getLineType().name();
            BigDecimal hours = PayPremiumRules.hoursInOvertimeColumn(lineType) ? li.getOvertimeHours() : li.getHoursWorked();
            int rateCents = PayPremiumRules.paidAtLineRate(lineType) ? li.getOvertimeRateCents() : li.getHourlyRateCents();
            lines.add(new PayLine(li.getShiftStartAt() == null ? null : li.getShiftStartAt().atZone(zone).toLocalDate(),
                    lineType, PayPremiumRules.label(lineType), hours == null ? BigDecimal.ZERO : hours,
                    rateCents, li.getGrossAmountCents()));
        }

        PayGuard g = new PayGuard(guard.getFullName(), guard.getEmployeeCode(), guard.getGrade(), guard.getPsiraNumber());
        PayPeriod p = new PayPeriod(period.getName(), period.getPeriodStart(), period.getPeriodEnd(), period.getStatus().name());
        return printer.print(SecurityDocuments.payStatement(printer.context(tenantId), g, p, lines));
    }
}
