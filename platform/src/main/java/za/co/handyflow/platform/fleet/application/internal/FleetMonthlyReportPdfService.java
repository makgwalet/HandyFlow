package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

/** The monthly fleet report PDF. Layout: {@code documents/fleet-monthly-report.html}. */
@Service
@RequiredArgsConstructor
public class FleetMonthlyReportPdfService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final FleetCostService costService;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer renderer;

    /** {@code month} defaults to the month just finished. The month in progress is allowed (it runs to today). */
    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId, YearMonth month) {
        ZonedDateTime now = ZonedDateTime.now(SAST);
        YearMonth thisMonth = YearMonth.from(now);
        YearMonth m = month != null ? month : thisMonth.minusMonths(1);
        if (m.isAfter(thisMonth)) throw new BusinessException("That month has not started yet.");

        var cur = costService.report(tenantId, m.atDay(1), end(m, now));
        var prev = costService.report(tenantId, m.minusMonths(1).atDay(1), m.minusMonths(1).atEndOfMonth());

        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(tenant == null ? null : tenant.companyName(),
                tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);
        FleetMonthlyReportModel doc = FleetMonthlyReportModel.of(brand.companyName(), m, cur, prev, now);
        return renderer.pdf("fleet-monthly-report", Map.of("doc", doc, "brand", brand));
    }

    private static java.time.LocalDate end(YearMonth m, ZonedDateTime now) {
        java.time.LocalDate last = m.atEndOfMonth();
        java.time.LocalDate today = now.toLocalDate();
        return last.isAfter(today) ? today : last;
    }
}
