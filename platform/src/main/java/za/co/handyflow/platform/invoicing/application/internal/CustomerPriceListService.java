package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.PriceListSummary;
import za.co.handyflow.platform.invoicing.domain.model.CustomerPriceRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/** Which catalogue price list a customer buys on, and the prices that follow from it. */
@Service
@RequiredArgsConstructor
public class CustomerPriceListService {
    public static final int MAX_ITEMS = 200;

    private final JdbcTemplate jdbc;
    private final CatalogueFacade catalogue;

    public record Assignment(UUID priceListId, String name) {}

    @Transactional(readOnly = true)
    public List<PriceListSummary> lists(TenantId tenantId) { return catalogue.priceLists(tenantId); }

    /** The customer's list, or null when they buy at the normal prices. A list that has since been deleted counts as none. */
    @Transactional(readOnly = true)
    public Assignment get(TenantId tenantId, UUID customerId) {
        List<UUID> ids = jdbc.queryForList("SELECT price_list_id FROM inv_customer_price_list WHERE tenant_id = ? AND customer_id = ?",
                UUID.class, tenantId.getValue(), customerId);
        if (ids.isEmpty()) return null;
        return catalogue.priceLists(tenantId).stream().filter(l -> l.id().equals(ids.get(0))).findFirst()
                .map(l -> new Assignment(l.id(), l.name())).orElse(null);
    }

    /** Sets the customer's list; null (or the default list) removes the assignment. */
    @Transactional
    public Assignment set(TenantId tenantId, UUID customerId, UUID priceListId, UUID userId) {
        if (priceListId == null) {
            jdbc.update("DELETE FROM inv_customer_price_list WHERE tenant_id = ? AND customer_id = ?", tenantId.getValue(), customerId);
            return null;
        }
        PriceListSummary list = catalogue.priceLists(tenantId).stream().filter(l -> l.id().equals(priceListId)).findFirst()
                .orElseThrow(() -> new HandyFlowException("That price list does not exist", HttpStatus.BAD_REQUEST, "UNKNOWN_PRICE_LIST"));
        if (list.defaultList()) {
            jdbc.update("DELETE FROM inv_customer_price_list WHERE tenant_id = ? AND customer_id = ?", tenantId.getValue(), customerId);
            return null;
        }
        jdbc.update("""
                INSERT INTO inv_customer_price_list (tenant_id, customer_id, price_list_id, updated_by) VALUES (?,?,?,?)
                ON CONFLICT (tenant_id, customer_id) DO UPDATE SET price_list_id = EXCLUDED.price_list_id, updated_at = NOW(), updated_by = EXCLUDED.updated_by
                """, tenantId.getValue(), customerId, priceListId, userId);
        return new Assignment(list.id(), list.name());
    }

    /** What this customer is charged for each item: their list's price where it has one, else the normal price. */
    @Transactional(readOnly = true)
    public Map<UUID, CustomerPriceRules.Price> prices(TenantId tenantId, UUID customerId, Collection<UUID> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) return Map.of();
        if (itemIds.size() > MAX_ITEMS) throw new HandyFlowException("Ask for at most " + MAX_ITEMS + " items at a time", HttpStatus.BAD_REQUEST, "TOO_MANY_ITEMS");
        Set<UUID> ids = new LinkedHashSet<>(itemIds);
        Map<UUID, BigDecimal> standard = new HashMap<>();
        for (UUID id : ids) catalogue.findItemById(tenantId, id).ifPresent(i -> { if (i.defaultPrice() != null) standard.put(id, i.defaultPrice()); });
        Assignment a = customerId == null ? null : get(tenantId, customerId);
        Map<UUID, BigDecimal> onList = a == null ? Map.of() : catalogue.pricesOnList(tenantId, a.priceListId(), ids);
        return CustomerPriceRules.resolve(ids, onList, standard);
    }
}
