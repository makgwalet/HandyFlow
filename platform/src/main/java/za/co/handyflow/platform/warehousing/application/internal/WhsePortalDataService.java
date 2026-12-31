package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantSession;
import za.co.handyflow.platform.warehousing.domain.model.WhseBillingInvoice;
import za.co.handyflow.platform.warehousing.domain.model.WhseClient;
import za.co.handyflow.platform.warehousing.domain.model.WhseInboundShipment;
import za.co.handyflow.platform.warehousing.domain.model.WhseInventory;
import za.co.handyflow.platform.warehousing.domain.model.WhseOutboundOrder;
import za.co.handyflow.platform.warehousing.domain.model.WhsePortalAccessGrant;
import za.co.handyflow.platform.warehousing.domain.repository.WhseBillingInvoiceRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseClientRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseInboundShipmentRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseInventoryRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseOutboundOrderRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhsePortalAccessGrantRepository;
import za.co.handyflow.platform.warehousing.dto.PortalClientSummaryResponse;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Client-portal-facing read side — direct analog of
 * CollAgencyPortalDataService. A client logged into the portal can see:
 * which clients (of this tenant's operator) they have access to, their
 * live stock position, inbound shipment status, outbound order status,
 * and billing invoice history — the client-facing value this module's
 * own domain analysis called out ("client inventory/order visibility,
 * self-service billing history").
 * <p>
 * Every method funnels through requireAccess() first, same "portal token
 * proves identity, the grant proves scope" split every other portal-data
 * service in this codebase already establishes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhsePortalDataService {

    /** What a client may see. DRAFT (awaiting approval) and REJECTED invoices are never shown to the client. */
    static final java.util.Set<String> ISSUED_STATUSES = java.util.Set.of("SENT", "PARTIAL", "PAID");

    private final WhsePortalAccessGrantRepository grantRepo;
    private final WhseClientRepository clientRepo;
    private final WhseInventoryRepository inventoryRepo;
    private final za.co.handyflow.platform.warehousing.domain.repository.WhseItemRepository itemRepo;
    private final WhseInboundShipmentRepository shipmentRepo;
    private final WhseOutboundOrderRepository orderRepo;
    private final WhseBillingInvoiceRepository invoiceRepo;

    @Transactional(readOnly = true)
    public List<PortalClientSummaryResponse> getMyClients(UUID portalUserId) {
        return grantRepo.findActiveGrantsForUser(portalUserId).stream()
                .map(g -> clientRepo.findById(g.getClientId())
                        .map(c -> new PortalClientSummaryResponse(c.getId(), c.getTradingName()))
                        .orElse(null))
                .filter(Objects::nonNull)
                .toList();
    }

    /** One item in one place, with the item's own code and name: a client does not know our ids. */
    public record StockRow(UUID id, UUID itemId, String sku, String description, String uom, java.math.BigDecimal qtyOnHand,
                           java.math.BigDecimal qtyAllocated, java.math.BigDecimal available, String status) {}

    @Transactional(readOnly = true)
    public List<StockRow> getMyInventory(UUID portalUserId, UUID clientId) {
        requireAccess(portalUserId, clientId);
        List<WhseInventory> stock = inventoryRepo.findAllForClient(resolveTenantId(clientId), clientId);
        // By id, so stock of an item that was taken off the list keeps its name.
        java.util.Map<UUID, za.co.handyflow.platform.warehousing.domain.model.WhseItem> items = new java.util.HashMap<>();
        itemRepo.findAllById(stock.stream().map(WhseInventory::getItemId).distinct().toList())
                .forEach(i -> { if (clientId.equals(i.getClientId())) items.put(i.getId(), i); });
        return stock.stream().map(s -> {
            var item = items.get(s.getItemId());
            return new StockRow(s.getId(), s.getItemId(), item == null ? null : item.getSku(), item == null ? null : item.getDescription(),
                    item == null ? null : item.getUom(), s.getQtyOnHand(), s.getQtyAllocated(), s.available(), s.getStatus());
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<WhseInboundShipment> getMyInboundShipments(UUID portalUserId, UUID clientId) {
        requireAccess(portalUserId, clientId);
        return shipmentRepo.findByClient(resolveTenantId(clientId), clientId,
                org.springframework.data.domain.Pageable.unpaged()).getContent();
    }

    @Transactional(readOnly = true)
    public List<WhseOutboundOrder> getMyOutboundOrders(UUID portalUserId, UUID clientId) {
        requireAccess(portalUserId, clientId);
        return orderRepo.findByClient(resolveTenantId(clientId), clientId,
                org.springframework.data.domain.Pageable.unpaged()).getContent();
    }

    @Transactional(readOnly = true)
    public List<WhseBillingInvoice> getMyBillingInvoices(UUID portalUserId, UUID clientId) {
        requireAccess(portalUserId, clientId);
        // Only invoices that have been issued. A prepared invoice waiting for approval, or a rejected one, is internal.
        return invoiceRepo.findByClient(resolveTenantId(clientId), clientId,
                org.springframework.data.domain.Pageable.unpaged()).getContent().stream()
                .filter(i -> ISSUED_STATUSES.contains(i.getStatus()))
                .toList();
    }

    private WhsePortalAccessGrant requireAccess(UUID portalUserId, UUID clientId) {
        return TenantSession.enter(grantRepo.findActiveGrant(portalUserId, clientId)
                .orElseThrow(() -> new HandyFlowException(
                        "You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS")), WhsePortalAccessGrant::getTenantId);
    }

    /**
     * The portal side deliberately has no TenantId in scope (the caller is
     * an external client, not staff of this tenant) — same sidestep every
     * other portal-data service in this codebase uses, resolving straight
     * off the client/grant row. clientRepo.findById() here is
     * intentionally NOT tenant-filtered for that reason; requireAccess()
     * above is what actually gates visibility.
     */
    private UUID resolveTenantId(UUID clientId) {
        WhseClient client = clientRepo.findById(clientId)
                .orElseThrow(() -> new HandyFlowException("Client not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        return client.getTenantId();
    }
}
