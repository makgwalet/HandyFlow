package za.co.handyflow.platform.catalogue.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItem;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CatalogueFacadeImpl implements CatalogueFacade {
    /** Optional so the constructor other code and tests use is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemPackRepository packs;

    private final CatalogueItemRepository itemRepository;
    /** Optional so the constructor other code and tests use is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.catalogue.domain.repository.CataloguePriceListRepository listRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CataloguePricingService pricingService;

    /** New selections only see sellable (ACTIVE) items. */
    @Override
    @Transactional(readOnly = true)
    public List<CatalogueItemSummary> searchItems(TenantId tenantId, String query) {
        var page = org.springframework.data.domain.PageRequest.of(0, za.co.handyflow.platform.catalogue.domain.model.SearchRules.PICKER_LIMIT);
        List<CatalogueItem> items = (query == null || query.isBlank())
                ? itemRepository.findAllSellable(tenantId, page)
                : itemRepository.searchSellable(tenantId, za.co.handyflow.platform.catalogue.domain.model.SearchRules.escapeLike(query.trim()), query.trim(), page);
        return items.stream().map(CatalogueFacadeImpl::toSummary).toList();
    }

    /** By id: any live item, in any status, so documents that already use it keep reading it. */
    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogueItemSummary> findItemById(TenantId tenantId, UUID itemId) {
        return itemRepository.findActiveById(tenantId, itemId).map(CatalogueFacadeImpl::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogueItemSummary> findItemByBarcode(TenantId tenantId, String barcode) {
        if (barcode == null || barcode.isBlank()) return Optional.empty();
        return itemRepository.findSellableByBarcode(tenantId, barcode.trim()).map(CatalogueFacadeImpl::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public List<za.co.handyflow.platform.catalogue.PriceListSummary> priceLists(TenantId tenantId) {
        if (listRepository == null) return List.of();
        return listRepository.findAllLive(tenantId).stream()
                .sorted(java.util.Comparator.comparing((za.co.handyflow.platform.catalogue.domain.model.CataloguePriceList l) -> !l.isDefaultList()).thenComparing(l -> l.getName() == null ? "" : l.getName()))
                .map(l -> new za.co.handyflow.platform.catalogue.PriceListSummary(l.getId(), l.getCode(), l.getName(), l.isDefaultList())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<UUID, java.math.BigDecimal> pricesOnList(TenantId tenantId, UUID priceListId, java.util.Collection<UUID> itemIds) {
        if (pricingService == null || itemIds == null || itemIds.isEmpty()) return java.util.Map.of();
        return pricingService.pricesOnList(tenantId, priceListId, itemRepository.findLiveByIds(tenantId, itemIds));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<za.co.handyflow.platform.catalogue.SaleTerms> saleTerms(TenantId tenantId, UUID itemId) {
        if (itemId == null) return Optional.empty();
        return itemRepository.findActiveById(tenantId, itemId)
                .map(i -> new za.co.handyflow.platform.catalogue.SaleTerms(i.getName(), i.getStatus().name(), i.getMinPrice()));
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<za.co.handyflow.platform.catalogue.PackInfo> packsOf(TenantId tenantId, UUID itemId) {
        if (itemId == null || packs == null) return java.util.List.of();
        var item = itemRepository.findActiveById(tenantId, itemId).orElse(null);
        if (item == null) return java.util.List.of();
        return packs.forItem(tenantId, itemId).stream().map(p -> new za.co.handyflow.platform.catalogue.PackInfo(p.getId(), p.getName(), p.getQuantity(),
                za.co.handyflow.platform.catalogue.domain.model.PackRules.packPrice(item.getDefaultPrice(), p.getQuantity(), p.getPrice()))).toList();
    }

    static CatalogueItemSummary toSummary(CatalogueItem item) {
        return new CatalogueItemSummary(
                item.getId(), item.getName(), item.getDescription(), item.getUnit(),
                item.getDefaultPrice(), item.getVatRate(),
                item.getCategory() != null ? item.getCategory().getName() : null,
                item.getSku(), item.getBarcode(), item.getItemType().name(), item.getStatus().name(), item.isVatExempt());
    }
}
