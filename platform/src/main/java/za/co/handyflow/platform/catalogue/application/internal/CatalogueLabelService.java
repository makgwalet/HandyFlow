package za.co.handyflow.platform.catalogue.application.internal;

import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Feature;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItem;
import za.co.handyflow.platform.catalogue.domain.model.LabelRules;
import za.co.handyflow.platform.catalogue.domain.model.LabelRules.Kind;
import za.co.handyflow.platform.catalogue.domain.model.LabelRules.Preset;
import za.co.handyflow.platform.catalogue.domain.model.LabelRules.Want;
import za.co.handyflow.platform.catalogue.domain.model.PriceSheetRules;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemRepository;
import za.co.handyflow.platform.catalogue.dto.LabelRequest;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Barcode and shelf labels on A4 sticker sheets. Cost is never read here. */
@Service
@RequiredArgsConstructor
public class CatalogueLabelService {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CatalogueEntitlements entitlements;

    private final CatalogueItemRepository itemRepository;
    private final TenantFacade tenantFacade;
    private final VatRateProvider vatRates;
    private final DocumentRenderer renderer;

    /** One label on a page. Positions and sizes are numbers only, so they are safe to write into a style. */
    public record Cell(String box, String name, String sku, String priceText, String codeText, String barcodeUri,
                       String nameStyle, String priceStyle, String barcodeStyle) {
        public boolean hasPrice() { return priceText != null; }
        public boolean hasBarcode() { return barcodeUri != null; }
        public boolean hasSku() { return sku != null && !sku.isBlank(); }
    }

    public record PageView(List<Cell> cells) {}

    @Transactional(readOnly = true)
    public byte[] pdf(TenantId tenantId, LabelRequest r) {
        if (entitlements != null) entitlements.requireFeature(tenantId, Feature.DOCUMENTS);
        Preset preset = LabelRules.preset(r.sheet());
        int start = LabelRules.startPosition(preset, r.startAt());

        List<UUID> order = new ArrayList<>(new LinkedHashSet<>(r.items().stream().map(LabelRequest.Item::itemId).toList()));
        Map<UUID, CatalogueItem> byId = new HashMap<>();
        itemRepository.findLiveByIds(tenantId, order).forEach(i -> byId.put(i.getId(), i));
        if (byId.size() != order.size()) throw new IllegalArgumentException("Some of those items no longer exist. Refresh the list and try again.");

        Map<UUID, Integer> copies = new HashMap<>();
        for (var it : r.items()) copies.merge(it.itemId(), LabelRules.copies(it.copies()), Integer::sum);
        List<Want> wants = new ArrayList<>();
        for (int i = 0; i < order.size(); i++) wants.add(new Want(i, copies.get(order.get(i))));
        var slots = LabelRules.layout(wants, preset, start);

        boolean showPrice = !Boolean.FALSE.equals(r.showPrice());
        final boolean inclusive = showPrice && Boolean.TRUE.equals(r.vatInclusive()) && vatRegistered(tenantId);

        double nameSize = Math.min(10, Math.max(6, preset.heightMm * 0.22));
        double priceSize = Math.min(16, Math.max(8, preset.heightMm * 0.38));
        double barH = Math.max(6, preset.heightMm * 0.34);
        Map<UUID, Cell> built = new HashMap<>();
        Map<String, String> images = new HashMap<>();

        List<List<Cell>> pages = new ArrayList<>();
        for (int p = 0; p < LabelRules.pageCount(slots); p++) pages.add(new ArrayList<>());
        for (var s : slots) {
            UUID id = order.get(s.index());
            CatalogueItem item = byId.get(id);
            Cell base = built.computeIfAbsent(id, k -> cellFor(item, showPrice, inclusive, images, nameSize, priceSize, barH));
            String box = String.format(Locale.ROOT, "left:%.2fmm;top:%.2fmm;width:%.2fmm;height:%.2fmm;",
                    preset.xMm(s.col(preset)), preset.yMm(s.row(preset)), preset.widthMm, preset.heightMm);
            pages.get(s.page()).add(new Cell(box, base.name(), base.sku(), base.priceText(), base.codeText(), base.barcodeUri(),
                    base.nameStyle(), base.priceStyle(), base.barcodeStyle()));
        }
        var views = pages.stream().map(PageView::new).toList();
        return renderer.pdf("labels", Map.of("pages", views, "outline", preset == Preset.PLAIN_3X8));
    }

    private boolean vatRegistered(TenantId tenantId) {
        var t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        return t != null && t.vatNumber() != null && !t.vatNumber().isBlank();
    }

    private Cell cellFor(CatalogueItem item, boolean showPrice, boolean inclusive, Map<String, String> images,
                         double nameSize, double priceSize, double barH) {
        String code = LabelRules.codeFor(item.getBarcode(), item.getSku());
        String uri = code == null ? null : images.computeIfAbsent(code, this::barcodePng);
        String price = null;
        if (showPrice && item.getDefaultPrice() != null) {
            var rate = item.getVatRate() == null ? vatRates.ratePercent() : item.getVatRate();
            price = DocumentFormat.money(PriceSheetRules.printed(item.getDefaultPrice(), rate, item.isVatExempt(), inclusive));
        }
        return new Cell("", item.getName(), item.getSku(), price, code, uri,
                String.format(Locale.ROOT, "font-size:%.1fpt;", nameSize),
                String.format(Locale.ROOT, "font-size:%.1fpt;", priceSize),
                String.format(Locale.ROOT, "height:%.1fmm;", barH));
    }

    /** The barcode as a PNG data URI, or null when it cannot be drawn (the label is then printed with its code as text only). */
    private String barcodePng(String code) {
        try {
            Kind kind = LabelRules.kind(code);
            BarcodeFormat format = kind == Kind.EAN_13 ? BarcodeFormat.EAN_13 : kind == Kind.EAN_8 ? BarcodeFormat.EAN_8 : BarcodeFormat.CODE_128;
            var matrix = new MultiFormatWriter().encode(code, format, 0, 0, Map.of(EncodeHintType.MARGIN, 2));
            // Scale each module to 4 pixels so the bars stay crisp when the PDF is printed.
            int scale = 4;
            var image = new java.awt.image.BufferedImage(matrix.getWidth() * scale, 60, java.awt.image.BufferedImage.TYPE_BYTE_BINARY);
            var g = image.createGraphics();
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, image.getWidth(), image.getHeight());
            g.setColor(java.awt.Color.BLACK);
            for (int x = 0; x < matrix.getWidth(); x++) if (matrix.get(x, 0)) g.fillRect(x * scale, 0, scale, image.getHeight());
            g.dispose();
            var out = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }
}
