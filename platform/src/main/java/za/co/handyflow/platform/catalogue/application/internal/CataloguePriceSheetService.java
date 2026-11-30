package za.co.handyflow.platform.catalogue.application.internal;

import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Feature;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItem;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItemStatus;
import za.co.handyflow.platform.catalogue.domain.model.PriceSheetRules;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemRepository;
import za.co.handyflow.platform.catalogue.domain.repository.CataloguePriceListRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The customer price list as a PDF: the company's name and logo, a "valid from" date, active items under category
 * headings, with or without VAT. Prices only; cost never enters this class.
 */
@Service
@RequiredArgsConstructor
public class CataloguePriceSheetService {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CatalogueEntitlements entitlements;

    private final CatalogueItemRepository itemRepository;
    private final CataloguePriceListRepository listRepository;
    private final CataloguePricingService pricing;
    private final TenantFacade tenantFacade;
    private final VatRateProvider vatRates;
    private final DocumentRenderer renderer;

    /** What the template prints. */
    public record SheetView(String companyName, String title, String listName, String validFromText, String validUntilText,
                            String vatNote, String footerLine, int itemCount, List<PriceSheetRules.Group> groups) {
        public boolean hasValidUntil() { return validUntilText != null; }
        public boolean empty() { return itemCount == 0; }
    }

    @Transactional(readOnly = true)
    public byte[] pdf(TenantId tenantId, UUID priceListId, boolean vatInclusive, LocalDate validUntil) {
        if (entitlements != null) entitlements.requireFeature(tenantId, Feature.DOCUMENTS);
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElseThrow(() -> new IllegalStateException("Tenant not found"));
        boolean registered = tenant.vatNumber() != null && !tenant.vatNumber().isBlank();
        boolean inclusive = vatInclusive && registered;

        var list = priceListId == null ? null : listRepository.findLiveById(tenantId, priceListId).orElse(null);
        var items = itemRepository.allLive(tenantId).stream().filter(i -> i.getStatus() == CatalogueItemStatus.ACTIVE).toList();
        Map<UUID, java.math.BigDecimal> prices = pricing.pricesOnList(tenantId, list == null ? null : list.getId(), items);

        List<PriceSheetRules.Row> rows = new ArrayList<>();
        for (CatalogueItem i : items) {
            var price = prices.get(i.getId());
            if (price == null) continue;
            var rate = i.getVatRate() == null ? vatRates.ratePercent() : i.getVatRate();
            rows.add(new PriceSheetRules.Row(i.getName(), i.getSku(), i.getUnit(),
                    i.getCategory() == null ? null : i.getCategory().getName(), price, rate, i.isVatExempt()));
        }
        var groups = PriceSheetRules.build(rows, inclusive);

        LocalDate today = LocalDate.now(CataloguePricingService.ZONE);
        String vatNote = !registered ? "" : inclusive ? "All prices include VAT." : "All prices exclude VAT.";
        List<String> footer = new ArrayList<>();
        footer.add(tenant.companyName());
        if (registered) footer.add("VAT No. " + tenant.vatNumber());
        if (tenant.phone() != null && !tenant.phone().isBlank()) footer.add(tenant.phone());
        if (tenant.email() != null && !tenant.email().isBlank()) footer.add(tenant.email());

        var view = new SheetView(tenant.companyName(), "Price list", list == null ? null : list.getName(), DocumentFormat.date(today),
                validUntil == null ? null : DocumentFormat.date(validUntil), vatNote, String.join(" · ", footer), PriceSheetRules.count(groups), groups);
        var brand = DocumentBranding.of(tenant.companyName(), tenantFacade.findBrandColor(tenantId).orElse(null), tenant.logoUrl(), null, true);
        return renderer.pdf("price-list", Map.of("doc", view, "brand", brand));
    }
}
