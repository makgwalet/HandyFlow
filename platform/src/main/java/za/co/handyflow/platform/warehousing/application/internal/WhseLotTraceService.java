package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.warehousing.application.internal.WhseLotTraceRules.Movement;
import za.co.handyflow.platform.warehousing.application.internal.WhseLotTraceRules.Position;
import za.co.handyflow.platform.warehousing.application.internal.WhseLotTraceRules.Summary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Recall trace for one lot: where it came in, every movement, where it sits now, and every order that held or took stock of it
 * with the customer it went to. Read only. Nothing here changes stock.
 */
@Service
@RequiredArgsConstructor
public class WhseLotTraceService {

    /** At most this many movements and orders are returned; the response says when more exist. */
    public static final int LIMIT = 2000;

    private final JdbcTemplate jdbc;

    public record LotHeader(UUID id, UUID clientId, String clientName, UUID itemId, String sku, String description, String lotNumber,
                            LocalDate expiryDate, LocalDate manufacturedDate, boolean blocked, String blockedReason) {}

    public record OrderRow(UUID orderId, String orderReference, String shipToName, String orderStatus, LocalDate shippedDate, String carrier,
                           String trackingNumber, String allocationStatus, BigDecimal qty, String locationCode) {}

    public record Trace(LotHeader lot, Summary summary, List<Position> positions, List<Movement> movements, List<OrderRow> orders, boolean truncated) {}

    @Transactional(readOnly = true)
    public Trace trace(TenantId tenantId, UUID lotId) {
        UUID t = tenantId.getValue();
        List<LotHeader> header = jdbc.query("""
                SELECT l.id, l.client_id, c.trading_name, l.item_id, it.sku, it.description, l.lot_number, l.expiry_date, l.manufactured_date, l.blocked, l.blocked_reason
                  FROM whse_lots l JOIN whse_items it ON it.id = l.item_id JOIN whse_clients c ON c.id = l.client_id
                 WHERE l.tenant_id = ? AND l.id = ?""",
                (rs, i) -> new LotHeader(rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class), rs.getString("trading_name"),
                        rs.getObject("item_id", UUID.class), rs.getString("sku"), rs.getString("description"), rs.getString("lot_number"),
                        rs.getDate("expiry_date") == null ? null : rs.getDate("expiry_date").toLocalDate(),
                        rs.getDate("manufactured_date") == null ? null : rs.getDate("manufactured_date").toLocalDate(),
                        rs.getBoolean("blocked"), rs.getString("blocked_reason")), t, lotId);
        if (header.isEmpty()) throw new ResourceNotFoundException("Lot", lotId.toString());

        List<Movement> movements = jdbc.query("""
                SELECT m.created_at, m.movement_type, m.qty_change, m.status, m.reference_type, m.reference_id, m.reference_number,
                       m.location_id, loc.code AS location_code, m.recorded_by_user_id
                  FROM whse_stock_movements m LEFT JOIN whse_locations loc ON loc.id = m.location_id
                 WHERE m.tenant_id = ? AND m.lot_id = ?
                 ORDER BY m.created_at, m.id LIMIT ?""",
                (rs, i) -> new Movement(rs.getTimestamp("created_at").toInstant(), rs.getString("movement_type"), rs.getBigDecimal("qty_change"),
                        rs.getString("status"), rs.getString("reference_type"), rs.getObject("reference_id", UUID.class), rs.getString("reference_number"),
                        rs.getObject("location_id", UUID.class), rs.getString("location_code"), rs.getObject("recorded_by_user_id", UUID.class)),
                t, lotId, LIMIT + 1);

        List<Position> positions = jdbc.query("""
                SELECT i.id, i.location_id, loc.code, i.status, i.qty_on_hand, i.qty_allocated
                  FROM whse_inventory i JOIN whse_locations loc ON loc.id = i.location_id
                 WHERE i.tenant_id = ? AND i.lot_id = ? AND (i.qty_on_hand > 0 OR i.qty_allocated > 0)
                 ORDER BY loc.code""",
                (rs, i) -> new Position(rs.getObject("id", UUID.class), rs.getObject("location_id", UUID.class), rs.getString("code"), rs.getString("status"),
                        rs.getBigDecimal("qty_on_hand"), rs.getBigDecimal("qty_allocated")), t, lotId);

        List<OrderRow> orders = jdbc.query("""
                SELECT o.id, o.order_reference, o.ship_to_name, o.status, o.shipped_date, o.carrier, o.tracking_number, a.status AS allocation_status, a.qty, loc.code
                  FROM whse_order_lot_allocations a
                  JOIN whse_outbound_orders o ON o.id = a.order_id
                  LEFT JOIN whse_locations loc ON loc.id = a.location_id
                 WHERE a.tenant_id = ? AND a.lot_id = ?
                 ORDER BY o.shipped_date NULLS LAST, o.order_reference, a.created_at LIMIT ?""",
                (rs, i) -> new OrderRow(rs.getObject("id", UUID.class), rs.getString("order_reference"), rs.getString("ship_to_name"), rs.getString("status"),
                        rs.getDate("shipped_date") == null ? null : rs.getDate("shipped_date").toLocalDate(), rs.getString("carrier"), rs.getString("tracking_number"),
                        rs.getString("allocation_status"), rs.getBigDecimal("qty"), rs.getString("code")), t, lotId, LIMIT + 1);

        boolean truncated = movements.size() > LIMIT || orders.size() > LIMIT;
        if (movements.size() > LIMIT) movements = movements.subList(0, LIMIT);
        if (orders.size() > LIMIT) orders = orders.subList(0, LIMIT);
        // The summary is worked out from what was returned. When the list is cut short, the summary says nothing about the cut-off part,
        // so the caller must read it together with the "truncated" flag.
        return new Trace(header.get(0), WhseLotTraceRules.summarise(movements, positions), positions, movements, orders, truncated);
    }
}
