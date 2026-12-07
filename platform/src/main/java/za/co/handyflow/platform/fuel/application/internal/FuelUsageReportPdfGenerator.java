package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fuel.domain.model.FuelDispatch;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * The monthly fuel usage report PDF: litres out and cost by vehicle, machine or customer. The layout is the shared HTML renderer's
 * template {@code resources/documents/fuel-usage-report.html}; grouping, sums and wording are in {@link FuelUsageReportModel}.
 * It carries the company's name, colour and logo like every other customer document. (It used to be drawn with OpenPDF, with a
 * hard-coded "HandyFlow" header.)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FuelUsageReportPdfGenerator {

    private final DocumentRenderer renderer;
    private final TenantFacade tenantFacade;

    public byte[] generate(TenantId tenantId, List<FuelDispatch> dispatches, Instant from, Instant to) {
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        String company = tenant == null ? null : tenant.companyName();
        DocumentBranding brand = DocumentBranding.of(company, tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Johannesburg"));
        FuelUsageReportModel doc = FuelUsageReportModel.of(dispatches, from, to, company, today);
        byte[] pdf = renderer.pdf("fuel-usage-report", Map.of("doc", doc, "brand", brand));
        log.info("[FUEL] Generated usage report PDF tenant={} bytes={}", tenantId, pdf.length);
        return pdf;
    }

    /** Same vehicle/machine/customer is one line however its name was typed; no id: typed name, ignoring case and spacing. */
    static String recipientKey(FuelDispatch d) {
        return FuelRecipientKey.of(d.getVehicleId(), d.getAssetId(), d.getCustomerId(), d.getRecipientName());
    }

    /** What the fuel cost us (tank average cost when it left); selling price only when no cost was recorded. */
    static BigDecimal unitCost(FuelDispatch d) {
        return d.getCostPerLitreAtSale() != null ? d.getCostPerLitreAtSale() : d.getPricePerLitre();
    }
}
