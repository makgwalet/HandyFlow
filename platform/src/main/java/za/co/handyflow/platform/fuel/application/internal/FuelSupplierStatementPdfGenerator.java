package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fuel.domain.model.FuelReceipt;
import za.co.handyflow.platform.fuel.domain.model.FuelSupplier;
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
import java.util.UUID;

/**
 * The supplier statement PDF: everything received from one supplier in a period. Layout is
 * {@code resources/documents/fuel-supplier-statement.html}; sums and wording are in {@link FuelSupplierStatementModel}. It carries the
 * company's name, colour and logo like every other customer document (it used to be drawn with OpenPDF under a fixed "HandyFlow" header).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FuelSupplierStatementPdfGenerator {

    private final DocumentRenderer renderer;
    private final TenantFacade tenantFacade;

    public byte[] generate(TenantId tenantId, FuelSupplier supplier, List<FuelReceipt> receipts, Map<UUID, String> tankNames, Instant from, Instant to) {
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        String company = tenant == null ? null : tenant.companyName();
        DocumentBranding brand = DocumentBranding.of(company, tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);
        FuelSupplierStatementModel doc = FuelSupplierStatementModel.of(supplier, receipts, tankNames, from, to, company, LocalDate.now(ZoneId.of("Africa/Johannesburg")));
        byte[] pdf = renderer.pdf("fuel-supplier-statement", Map.of("doc", doc, "brand", brand));
        log.info("[FUEL] Generated supplier statement PDF tenant={} supplier={} bytes={}", tenantId, supplier.getId(), pdf.length);
        return pdf;
    }
}
