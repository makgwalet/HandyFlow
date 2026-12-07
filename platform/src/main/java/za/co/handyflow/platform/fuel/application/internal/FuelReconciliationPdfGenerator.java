package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fuel.domain.model.DipReading;
import za.co.handyflow.platform.fuel.domain.model.FuelTank;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * The tank reconciliation PDF: dip readings against the book level, for a depot manager to hand to operations or security.
 * Layout is {@code resources/documents/fuel-reconciliation.html}; sums and wording are in {@link FuelReconciliationModel}. It carries the
 * company's name, colour and logo (it used to be drawn with OpenPDF under a fixed "HandyFlow" header, with the company name read from a
 * guessed {@code tenants.name} column).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FuelReconciliationPdfGenerator {

    private final DocumentRenderer renderer;
    private final TenantFacade tenantFacade;

    public byte[] generate(TenantId tenantId, FuelTank tank, List<DipReading> readings, Instant from, Instant to) {
        return generate(tenantId, tank, readings, from, to, DipReading::hasNegativeVariance);
    }

    /** {@code flagged} says which readings below the book are marked as a shortage (the company's dip tolerance, from the service). */
    public byte[] generate(TenantId tenantId, FuelTank tank, List<DipReading> readings, Instant from, Instant to,
                           java.util.function.Predicate<DipReading> flagged) {
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        String company = tenant == null ? null : tenant.companyName();
        DocumentBranding brand = DocumentBranding.of(company, tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);
        FuelReconciliationModel doc = FuelReconciliationModel.of(tank, readings, from, to, company, LocalDate.now(ZoneId.of("Africa/Johannesburg")), flagged);
        byte[] pdf = renderer.pdf("fuel-reconciliation", Map.of("doc", doc, "brand", brand));
        log.info("[FUEL] Generated reconciliation PDF tenant={} tank={} bytes={}", tenantId, tank.getId(), pdf.length);
        return pdf;
    }
}
