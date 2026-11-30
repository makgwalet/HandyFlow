package za.co.handyflow.platform.catalogue.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueService.Caller;
import za.co.handyflow.platform.catalogue.domain.model.*;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueAuditEventRepository;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemPackRepository;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemRepository;
import za.co.handyflow.platform.catalogue.dto.ItemPackRequest;
import za.co.handyflow.platform.catalogue.dto.ItemPackResponse;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Pack sizes of an item: buy by the box of 12, sell by the each. */
@Service
@RequiredArgsConstructor
public class CataloguePackService {

    private final CatalogueItemRepository itemRepository;
    private final CatalogueItemPackRepository packRepository;
    private final CatalogueAuditEventRepository auditRepository;

    @Transactional(readOnly = true)
    public List<ItemPackResponse> list(TenantId tenantId, UUID itemId, Caller caller) {
        CatalogueItem item = load(tenantId, itemId);
        return packRepository.forItem(tenantId, itemId).stream().map(p -> response(item, p)).toList();
    }

    @Transactional
    public ItemPackResponse add(TenantId tenantId, UUID itemId, ItemPackRequest r, Caller caller) {
        CatalogueItem item = load(tenantId, itemId);
        var existing = packRepository.forItem(tenantId, itemId);
        if (existing.size() >= PackRules.MAX_PACKS) throw new IllegalArgumentException("An item can have at most " + PackRules.MAX_PACKS + " pack sizes.");
        String name = PackRules.name(r.name());
        var qty = PackRules.quantity(r.quantity());
        if (existing.stream().anyMatch(p -> p.getName().equalsIgnoreCase(name))) throw new ConflictException("This item already has a pack called '" + name + "'.");
        var price = r.price() == null ? null : CatalogueRules.checkMoney("The pack price", r.price());
        if (price != null && !caller.canWritePrices()) throw new org.springframework.security.access.AccessDeniedException("You are not allowed to set prices.");
        var saved = packRepository.save(CatalogueItemPack.of(tenantId, itemId, name, qty, price, caller.userId()));
        audit(tenantId, item, "Added pack " + name + " of " + qty.stripTrailingZeros().toPlainString(), caller);
        return response(item, saved);
    }

    @Transactional
    public void remove(TenantId tenantId, UUID itemId, UUID packId, Caller caller) {
        CatalogueItem item = load(tenantId, itemId);
        var p = packRepository.findOne(tenantId, itemId, packId).orElseThrow(() -> new ResourceNotFoundException("CatalogueItemPack", packId.toString()));
        packRepository.delete(p);
        audit(tenantId, item, "Removed pack " + p.getName(), caller);
    }

    private ItemPackResponse response(CatalogueItem item, CatalogueItemPack p) {
        return new ItemPackResponse(p.getId(), p.getName(), p.getQuantity(), PackRules.packPrice(item.getDefaultPrice(), p.getQuantity(), p.getPrice()), p.getPrice() != null);
    }

    private CatalogueItem load(TenantId tenantId, UUID itemId) {
        return itemRepository.findActiveById(tenantId, itemId).orElseThrow(() -> new ResourceNotFoundException("CatalogueItem", itemId.toString()));
    }

    private void audit(TenantId tenantId, CatalogueItem item, String detail, Caller caller) {
        auditRepository.save(CatalogueAuditEvent.of(tenantId, "ITEM", item.getId(), item.getName(), CatalogueAuditAction.PACKS_CHANGED, detail, caller.userId()));
    }
}
