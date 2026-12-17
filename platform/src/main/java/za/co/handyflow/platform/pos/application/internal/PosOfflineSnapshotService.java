package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.pos.dto.PosOfflineDtos.Snapshot;
import za.co.handyflow.platform.pos.dto.PosOfflineDtos.SnapshotItem;
import za.co.handyflow.platform.pos.dto.StockItemResponse;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The offline price list (O3): the sellable items with the prices, VAT and tax classes the server would apply now, and stock as it stands.
 * Read only. Refused unless offline selling is switched on and set up, so a business that has not turned it on hands nothing out.
 */
@Service
@RequiredArgsConstructor
public class PosOfflineSnapshotService {

    private final PosOfflineService offline;
    private final PosService pos;

    /** `sinceVersion` is the version the till already holds; when it is still current, no items are sent. */
    @Transactional(readOnly = true)
    public Snapshot snapshot(TenantId tenantId, String sinceVersion) {
        var settings = offline.settings(tenantId);
        if (!settings.ready()) throw new BusinessException("Offline selling is not switched on for this business.");

        var page = pos.getStockItems(tenantId, PageRequest.of(0, PosOfflineSnapshotRules.MAX_ITEMS + 1));
        if (page.getContent().size() > PosOfflineSnapshotRules.MAX_ITEMS) {
            throw new BusinessException("There are more than " + PosOfflineSnapshotRules.MAX_ITEMS
                    + " items, which is too many for an offline price list. Ask support to raise the limit.");
        }
        boolean inclusive = pos.pricesIncludeVatFor(tenantId);
        List<SnapshotItem> items = new ArrayList<>();
        List<PosOfflineSnapshotRules.Line> lines = new ArrayList<>();
        int skipped = 0;
        for (StockItemResponse s : page.getContent()) {
            if (!PosOfflineSnapshotRules.sellable(s.catalogueItemId(), s.sellingPrice())) { skipped++; continue; }
            var vat = pos.vatInfoFor(tenantId, s.catalogueItemId());
            items.add(new SnapshotItem(s.catalogueItemId(), s.itemName(), s.sku(), s.barcode(), s.sellingPrice(), vat.rate(), vat.taxClass(), s.qtyOnHand()));
            lines.add(new PosOfflineSnapshotRules.Line(s.catalogueItemId(), s.itemName(), s.sku(), s.barcode(), s.sellingPrice(), vat.rate(), vat.taxClass()));
        }
        String version = PosOfflineSnapshotRules.version(lines, inclusive);
        Instant now = Instant.now();
        if (version.equals(sinceVersion)) {
            return new Snapshot(version, now, inclusive, settings.maxSnapshotAgeHours(), items.size(), skipped, true, List.of());
        }
        items.sort(Comparator.comparing(SnapshotItem::itemName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return new Snapshot(version, now, inclusive, settings.maxSnapshotAgeHours(), items.size(), skipped, false, items);
    }
}
