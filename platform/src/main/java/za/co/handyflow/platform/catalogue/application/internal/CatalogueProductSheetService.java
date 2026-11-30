package za.co.handyflow.platform.catalogue.application.internal;

import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Feature;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.domain.model.*;
import za.co.handyflow.platform.catalogue.domain.repository.*;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** One item as a sales sheet: picture, description, attributes, variants, package parts and pack sizes. Prices only; cost never enters this class. */
@Service
@RequiredArgsConstructor
public class CatalogueProductSheetService {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CatalogueEntitlements entitlements;

    private final CatalogueItemRepository itemRepository;
    private final CatalogueItemMediaRepository mediaRepository;
    private final CatalogueBundleComponentRepository componentRepository;
    private final CatalogueItemPackRepository packRepository;
    private final CatalogueStructureService structure;
    private final FileStorageService storage;
    private final TenantFacade tenantFacade;
    private final VatRateProvider vatRates;
    private final DocumentRenderer renderer;

    public record Row(String name, String detail, String priceText) {}

    /** What the template prints. */
    public record SheetView(String companyName, String name, String description, String category, String brand, String sku, String barcode,
                            String unit, String priceText, String vatNote, String imageUri, String footerLine, String dateText,
                            List<ProductSheetRules.AttrRow> attributes, List<Row> variants, List<String> parts, List<Row> packs, List<String> documents) {
        public boolean hasImage() { return imageUri != null; }
        public boolean hasDescription() { return description != null && !description.isBlank(); }
        public boolean hasPrice() { return priceText != null; }
    }

    @Transactional(readOnly = true)
    public byte[] pdf(TenantId tenantId, UUID itemId, boolean vatInclusive) {
        if (entitlements != null) entitlements.requireFeature(tenantId, Feature.DOCUMENTS);
        CatalogueItem item = itemRepository.findActiveById(tenantId, itemId).orElseThrow(() -> new ResourceNotFoundException("CatalogueItem", itemId.toString()));
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElseThrow(() -> new IllegalStateException("Tenant not found"));
        boolean registered = tenant.vatNumber() != null && !tenant.vatNumber().isBlank();
        boolean inclusive = vatInclusive && registered;

        var attrs = ProductSheetRules.attributeRows(structure.valuesFor(tenantId, itemId).stream()
                .map(a -> new ProductSheetRules.Attr(a.label(), a.type(), a.value())).toList());

        List<Row> variants = new ArrayList<>();
        for (var v : itemRepository.findVariants(tenantId, itemId)) {
            if (v.getStatus() != CatalogueItemStatus.ACTIVE) continue;
            variants.add(new Row(v.getVariantLabel() != null ? v.getVariantLabel().replace("|", " / ") : v.getName(), v.getSku() == null ? "" : v.getSku(), priceText(v, inclusive)));
        }

        List<String> parts = new ArrayList<>();
        var comps = componentRepository.forBundle(tenantId, itemId);
        if (!comps.isEmpty()) {
            Map<UUID, CatalogueItem> byId = itemRepository.findLiveByIds(tenantId, comps.stream().map(CatalogueBundleComponent::getComponentItemId).toList())
                    .stream().collect(Collectors.toMap(CatalogueItem::getId, i -> i));
            for (var c : comps) {
                var part = byId.get(c.getComponentItemId());
                if (part != null) parts.add(ProductSheetRules.partText(c.getQuantity(), part.getName()));
            }
        }

        List<Row> packs = packRepository.forItem(tenantId, itemId).stream().map(p -> {
            var price = PackRules.packPrice(item.getDefaultPrice(), p.getQuantity(), p.getPrice());
            var shown = price == null ? null : DocumentFormat.money(PriceSheetRules.printed(price, rate(item), item.isVatExempt(), inclusive));
            return new Row(p.getName(), p.getQuantity().stripTrailingZeros().toPlainString() + " " + item.getUnit(), shown);
        }).toList();

        String image = null;
        List<String> documents = new ArrayList<>();
        for (var m : mediaRepository.forItem(tenantId, itemId)) {
            if (m.getKind() == MediaRules.Kind.DOCUMENT) { documents.add(m.getTitle() != null && !m.getTitle().isBlank() ? m.getTitle() : m.getFileName()); continue; }
            if (image == null && ("image/png".equalsIgnoreCase(m.getContentType()) || "image/jpeg".equalsIgnoreCase(m.getContentType()))) {
                image = readImage(m);
            }
        }
        var primary = mediaRepository.primaryOf(tenantId, itemId);
        if (primary.isPresent() && ("image/png".equalsIgnoreCase(primary.get().getContentType()) || "image/jpeg".equalsIgnoreCase(primary.get().getContentType()))) {
            String p = readImage(primary.get());
            if (p != null) image = p;
        }

        List<String> footer = new ArrayList<>();
        footer.add(tenant.companyName());
        if (registered) footer.add("VAT No. " + tenant.vatNumber());
        if (tenant.phone() != null && !tenant.phone().isBlank()) footer.add(tenant.phone());
        if (tenant.email() != null && !tenant.email().isBlank()) footer.add(tenant.email());

        var view = new SheetView(tenant.companyName(), item.getName(), item.getDescription(), item.getCategory() == null ? null : item.getCategory().getName(),
                item.getBrand(), item.getSku(), item.getBarcode(), item.getUnit(), priceText(item, inclusive), !registered ? "" : inclusive ? "Prices include VAT." : "Prices exclude VAT.",
                image, String.join(" · ", footer), DocumentFormat.date(java.time.LocalDate.now(CataloguePricingService.ZONE)),
                attrs, variants, parts, packs, documents);
        var brand = DocumentBranding.of(tenant.companyName(), tenantFacade.findBrandColor(tenantId).orElse(null), tenant.logoUrl(), null, true);
        return renderer.pdf("product-sheet", Map.of("doc", view, "brand", brand));
    }

    private java.math.BigDecimal rate(CatalogueItem i) { return i.getVatRate() == null ? vatRates.ratePercent() : i.getVatRate(); }

    private String priceText(CatalogueItem i, boolean inclusive) {
        if (i.getDefaultPrice() == null) return null;
        return DocumentFormat.money(PriceSheetRules.printed(i.getDefaultPrice(), rate(i), i.isVatExempt(), inclusive));
    }

    private String readImage(CatalogueItemMedia m) {
        try { return ProductSheetRules.imageDataUri(storage.retrieve(m.getStorageKey())); }
        catch (Exception e) { return null; }
    }
}
