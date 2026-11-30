package za.co.handyflow.platform.catalogue;

import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public entry point for other modules that need catalogue item data.
 * Already correctly used by invoicing.application.internal.QuoteService.
 * <p>
 * ADDED: findItemByBarcode(). Previously only searchItems()/findItemById()
 * existed here, so pos.application.internal.PosService reached directly
 * into catalogue.domain.repository.CatalogueItemRepository and
 * catalogue.domain.model.CatalogueItem instead — a real boundary
 * violation (see HandyFlow BOS Discovery doc, Section 27.2/34), and one
 * that also relied on reflection (cat.getClass().getMethod("getName")
 * etc.) to read fields off the entity it wasn't supposed to have direct
 * access to in the first place. That reflection already silently broke
 * once for isVatExempt()/vatRate (see PosService's own code comment on
 * that fix) and was silently broken a second time for a nonexistent
 * getSku() method the whole time. Using this facade's typed
 * CatalogueItemSummary fixes both the boundary violation and the
 * reflection fragility in one move.
 */
public interface CatalogueFacade {

    List<CatalogueItemSummary> searchItems(TenantId tenantId, String query);

    Optional<CatalogueItemSummary> findItemById(TenantId tenantId, UUID itemId);

    /**
     * For POS terminal barcode scanning. Matches
     * CatalogueItemRepository.findByTenantIdAndBarcode()'s existing
     * behaviour exactly — same native query, same "not yet a real Java
     * field, ALTER TABLE'd column read via native SQL" situation that
     * query's own comment documents. Not this facade's job to fix that
     * underlying TODO; just to stop letting callers reach past it directly.
     */
    Optional<CatalogueItemSummary> findItemByBarcode(TenantId tenantId, String barcode);

    /** The live price lists of the company, the default (Retail) one first. */
    default List<PriceListSummary> priceLists(TenantId tenantId) { return List.of(); }

    /**
     * The price of each item on one price list. The default list, or a list with no price for an item, gives the item's own
     * selling price only for the default list; other lists have a price only where one has been applied. Items with no
     * price are left out.
     */
    default java.util.Map<UUID, java.math.BigDecimal> pricesOnList(TenantId tenantId, UUID priceListId, java.util.Collection<UUID> itemIds) { return java.util.Map.of(); }

    /**
     * Whether, and at what lowest price, an item may be put on a new document line. Empty when the item does not exist or is deleted.
     * Other modules use it so a suspended, discontinued or archived item, or a price under the item's minimum, is not sold.
     */
    default Optional<SaleTerms> saleTerms(TenantId tenantId, UUID itemId) { return Optional.empty(); }

    /** The pack sizes of an item (box of 12, case of 48): how many of its own unit each holds and what one pack sells for. Empty when none. */
    default java.util.List<PackInfo> packsOf(TenantId tenantId, UUID itemId) { return java.util.List.of(); }
}
