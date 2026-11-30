package za.co.handyflow.platform.catalogue.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueService.Caller;
import za.co.handyflow.platform.catalogue.domain.model.BarcodeRules;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueAuditAction;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueAuditEvent;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItem;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItemBarcode;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueAuditEventRepository;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemBarcodeRepository;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemRepository;
import za.co.handyflow.platform.catalogue.dto.ItemBarcodeRequest;
import za.co.handyflow.platform.catalogue.dto.ItemBarcodeResponse;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.security.SecureRandom;
import java.util.List;
import java.util.UUID;

/** Extra barcodes on an item: a case, an inner pack, a supplier's code. The till finds the item with any of them. */
@Service
@RequiredArgsConstructor
public class CatalogueBarcodeService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CatalogueItemRepository itemRepository;
    private final CatalogueItemBarcodeRepository barcodeRepository;
    private final CatalogueAuditEventRepository auditRepository;

    @Transactional(readOnly = true)
    public List<ItemBarcodeResponse> list(TenantId tenantId, UUID itemId) {
        load(tenantId, itemId);
        return barcodeRepository.forItem(tenantId, itemId).stream().map(b -> new ItemBarcodeResponse(b.getId(), b.getBarcode(), b.getNote())).toList();
    }

    @Transactional
    public ItemBarcodeResponse add(TenantId tenantId, UUID itemId, ItemBarcodeRequest r, Caller caller) {
        CatalogueItem item = load(tenantId, itemId);
        if (barcodeRepository.countForItem(tenantId, itemId) >= BarcodeRules.MAX_EXTRA)
            throw new IllegalArgumentException("An item can have at most " + BarcodeRules.MAX_EXTRA + " extra barcodes.");
        boolean generate = Boolean.TRUE.equals(r.generate()) && (r.barcode() == null || r.barcode().isBlank());
        String code = generate ? generateFree(tenantId) : BarcodeRules.clean(r.barcode());
        String note = BarcodeRules.note(r.note());
        if (item.getBarcode() != null && item.getBarcode().equalsIgnoreCase(code)) throw new ConflictException("That is already this item's own barcode.");
        if (barcodeRepository.forItem(tenantId, itemId).stream().anyMatch(b -> b.getBarcode().equalsIgnoreCase(code)))
            throw new ConflictException("This item already has that barcode.");
        if (itemRepository.barcodeTaken(tenantId, code, itemId)) throw new ConflictException("Another item already uses the barcode '" + code + "'.");
        var saved = barcodeRepository.save(CatalogueItemBarcode.of(tenantId, itemId, code, note, caller.userId()));
        audit(tenantId, item, "Added barcode " + code + (note == null ? "" : " (" + note + ")"), caller);
        return new ItemBarcodeResponse(saved.getId(), saved.getBarcode(), saved.getNote());
    }

    @Transactional
    public void remove(TenantId tenantId, UUID itemId, UUID barcodeId, Caller caller) {
        CatalogueItem item = load(tenantId, itemId);
        var b = barcodeRepository.findOne(tenantId, itemId, barcodeId).orElseThrow(() -> new ResourceNotFoundException("CatalogueItemBarcode", barcodeId.toString()));
        barcodeRepository.delete(b);
        audit(tenantId, item, "Removed barcode " + b.getBarcode(), caller);
    }

    private String generateFree(TenantId tenantId) {
        for (int i = 0; i < 20; i++) {
            String code = BarcodeRules.generate(RANDOM);
            if (!itemRepository.barcodeTaken(tenantId, code, new UUID(0L, 0L))) return code;
        }
        throw new IllegalStateException("Could not make a free barcode. Try again.");
    }

    private CatalogueItem load(TenantId tenantId, UUID itemId) {
        return itemRepository.findActiveById(tenantId, itemId).orElseThrow(() -> new ResourceNotFoundException("CatalogueItem", itemId.toString()));
    }

    private void audit(TenantId tenantId, CatalogueItem item, String detail, Caller caller) {
        auditRepository.save(CatalogueAuditEvent.of(tenantId, "ITEM", item.getId(), item.getName(), CatalogueAuditAction.BARCODE_CHANGED, detail, caller.userId()));
    }
}
