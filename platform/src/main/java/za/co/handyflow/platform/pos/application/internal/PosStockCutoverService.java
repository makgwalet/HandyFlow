package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.pos.domain.model.PosStockItem;
import za.co.handyflow.platform.pos.domain.repository.PosCashSessionRepository;
import za.co.handyflow.platform.pos.domain.repository.PosStockItemRepository;
import za.co.handyflow.platform.pos.dto.StockCopyResult;
import za.co.handyflow.platform.pos.dto.StockCutoverReport;
import za.co.handyflow.platform.pos.dto.StockCutoverReport.Finding;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.StockFacade;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Moves a tenant's POS stock into Supply Chain (design: POS_STOCK_FACADE_DESIGN.md, section 4). Four steps, each its own
 * call, none automatic: a read-only report, a copy of balances, the switch, and a way back until the first sale.
 * Nothing here runs for a tenant unless someone with POS_ADMIN calls it.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PosStockCutoverService {

    private final PosStockItemRepository stockItemRepo;
    private final PosCashSessionRepository cashSessionRepo;
    private final JdbcTemplate jdbc;
    private final CatalogueFacade catalogue;
    private final StockFacade stockFacade;
    private final PosSettingsService settings;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public StockCutoverReport report(TenantId tenantId) {
        return build(tenantId, loadItems(tenantId));
    }

    @Transactional
    public StockCopyResult copyBalances(TenantId tenantId, UUID userId) {
        requireSource(tenantId, "POS", "Stock is already kept in Supply Chain for this business.");
        List<PosStockCutoverRules.Item> items = loadItems(tenantId);
        List<Finding> before = findings(tenantId, items);
        if (PosStockCutoverRules.blocksCopy(before)) throw refuse("Cannot copy balances yet", before);

        UUID location = stockFacade.storeLocation(tenantId);
        Map<UUID, PosStockItem> byCatalogue = stockItemRepo.findAllForTenant(tenantId).stream()
                .collect(Collectors.toMap(PosStockItem::getCatalogueItemId, s -> s, (a, b) -> a));
        List<StockFacade.OpeningLine> lines = new ArrayList<>();
        for (PosStockCutoverRules.Item i : items) {
            if (!i.migratable() || i.posQty().signum() <= 0) continue;
            PosStockItem s = byCatalogue.get(i.catalogueItemId());
            lines.add(new StockFacade.OpeningLine(i.catalogueItemId(), i.posQty(), s.getCostPrice(),
                    s.getReorderLevel(), s.getReorderQty()));
        }
        StockFacade.OpeningResult r = lines.isEmpty() ? new StockFacade.OpeningResult(0, 0, List.of())
                : stockFacade.openBalances(tenantId, location, lines, userId, null);

        trail.record(tenantId, "POS_STOCK_BALANCES_COPIED", "POS_SETTINGS", tenantId.getValue(), null,
                Map.of("applied", r.applied(), "alreadyDone", r.alreadyDone(), "conflicts", r.conflicts().size()));
        log.info("[POS] Stock balances copied for tenant {}: applied={} alreadyDone={} conflicts={}",
                tenantId.getValue(), r.applied(), r.alreadyDone(), r.conflicts().size());
        boolean ready = PosStockCutoverRules.ready(findings(tenantId, loadItems(tenantId)));
        return new StockCopyResult(r.applied(), r.alreadyDone(), r.conflicts().size(), ready);
    }

    @Transactional
    public StockCutoverReport switchToSupplyChain(TenantId tenantId, UUID userId) {
        requireSource(tenantId, "POS", "Stock is already kept in Supply Chain for this business.");
        // Hold the POS stock rows while the final check runs so a sale cannot slip between the check and the switch.
        jdbc.queryForList("SELECT id FROM pos_stock_items WHERE tenant_id = ? FOR UPDATE", tenantId.getValue());
        StockCutoverReport report = build(tenantId, loadItems(tenantId));
        if (!report.readyToSwitch()) throw refuse("Cannot switch yet", report.findings());

        settings.setStockSource(tenantId, "SUPPLYCHAIN");
        trail.record(tenantId, "POS_STOCK_SOURCE_CHANGED", "POS_SETTINGS", tenantId.getValue(),
                Map.of("stockSource", "POS"), Map.of("stockSource", "SUPPLYCHAIN", "by", String.valueOf(userId)));
        log.info("[POS] Tenant {} now sells from Supply Chain stock (by {})", tenantId.getValue(), userId);
        return report(tenantId);
    }

    /** Back to POS's own stock. Only until the first sale, refund or void has moved Supply Chain stock. */
    @Transactional
    public StockCutoverReport revertToPos(TenantId tenantId, UUID userId) {
        requireSource(tenantId, "SUPPLYCHAIN", "Stock is already kept in POS for this business.");
        if (stockFacade.hasPosMovements(tenantId)) {
            throw new BusinessException("Cannot go back: sales, refunds or voids have already moved stock in Supply Chain. "
                    + "Going back would leave POS and Supply Chain disagreeing.");
        }
        settings.setStockSource(tenantId, "POS");
        trail.record(tenantId, "POS_STOCK_SOURCE_CHANGED", "POS_SETTINGS", tenantId.getValue(),
                Map.of("stockSource", "SUPPLYCHAIN"), Map.of("stockSource", "POS", "by", String.valueOf(userId)));
        log.info("[POS] Tenant {} back on POS stock (by {})", tenantId.getValue(), userId);
        return report(tenantId);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void requireSource(TenantId tenantId, String expected, String message) {
        if (!expected.equals(settings.stockSource(tenantId))) throw new BusinessException(message);
    }

    private static BusinessException refuse(String headline, List<Finding> findings) {
        String why = findings.stream().filter(Finding::blocking).map(Finding::message).collect(Collectors.joining(" "));
        return new BusinessException(headline + ". " + why);
    }

    private StockCutoverReport build(TenantId tenantId, List<PosStockCutoverRules.Item> items) {
        List<Finding> findings = findings(tenantId, items);
        return new StockCutoverReport(settings.stockSource(tenantId), PosStockCutoverRules.ready(findings),
                findings, PosStockCutoverRules.rows(items));
    }

    private List<Finding> findings(TenantId tenantId, List<PosStockCutoverRules.Item> items) {
        UUID tid = tenantId.getValue();
        Integer drafts = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pos_stock_adjustments WHERE tenant_id = ? AND status = 'DRAFT'", Integer.class, tid);
        Integer openPos = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pos_purchase_orders WHERE tenant_id = ? AND status IN ('DRAFT','ORDERED','PARTIALLY_RECEIVED')",
                Integer.class, tid);
        boolean openSession = cashSessionRepo.findOpenSession(tenantId).isPresent();
        return PosStockCutoverRules.findings(items, drafts == null ? 0 : drafts, openPos == null ? 0 : openPos, openSession);
    }

    private List<PosStockCutoverRules.Item> loadItems(TenantId tenantId) {
        List<PosStockItem> pos = stockItemRepo.findAllForTenant(tenantId);
        Optional<UUID> location = stockFacade.existingStoreLocation(tenantId);
        Map<UUID, StockFacade.Availability> sc = location.isEmpty() || pos.isEmpty() ? Map.of()
                : stockFacade.availability(tenantId, location.get(),
                        pos.stream().map(PosStockItem::getCatalogueItemId).toList());
        List<PosStockCutoverRules.Item> out = new ArrayList<>();
        for (PosStockItem s : pos) {
            Optional<CatalogueItemSummary> c = catalogue.findItemById(tenantId, s.getCatalogueItemId());
            StockFacade.Availability a = sc.get(s.getCatalogueItemId());
            out.add(new PosStockCutoverRules.Item(s.getCatalogueItemId(),
                    c.map(CatalogueItemSummary::name).orElse("Unknown item " + s.getCatalogueItemId()),
                    s.isTrackStock(), s.getQtyOnHand(), c.isPresent(), c.map(CatalogueItemSummary::itemType).orElse(null),
                    a == null ? null : a.onHand()));
        }
        return out;
    }
}
