package za.co.handyflow.platform.warehousing.application.internal.documents;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocModels.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reads what the Warehousing documents print that their callers have not loaded already. Read only; every query is limited to the tenant. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WhseDocumentReader {

    private final JdbcTemplate jdbc;

    // ── invoice ───────────────────────────────────────────────────────────────

    static final String STORAGE_SQL = """
            SELECT i.sku, i.description, count(DISTINCT a.accrual_date), sum(a.qty_on_hand - a.free_qty), sum(a.free_qty),
                   a.monthly_rate, a.days_per_month, sum(a.amount)
              FROM whse_storage_accruals a JOIN whse_items i ON i.id = a.item_id
             WHERE a.tenant_id = ? AND a.billing_invoice_id = ? AND a.monthly_rate > 0
             GROUP BY i.sku, i.description, a.item_id, a.monthly_rate, a.days_per_month
             ORDER BY i.sku, a.monthly_rate""";

    /** The daily storage behind an invoice, added up per item and rate (goods charged per position have no unit rate and are left out). Empty for invoices from before daily storage was recorded. */
    public List<StorageLine> storage(TenantId tenantId, UUID invoiceId) {
        return jdbc.query(STORAGE_SQL, (rs, n) -> new StorageLine(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getBigDecimal(4),
                rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getInt(7), rs.getBigDecimal(8)), tenantId.getValue(), invoiceId);
    }

    static final String POSITIONS_SQL = """
            SELECT count(DISTINCT a.location_id), count(*), a.monthly_fee, a.days_per_month, sum(a.amount)
              FROM whse_location_accruals a
             WHERE a.tenant_id = ? AND a.billing_invoice_id = ? AND NOT a.free_days_waived
             GROUP BY a.monthly_fee, a.days_per_month
             ORDER BY a.monthly_fee""";

    public List<PositionLine> positions(TenantId tenantId, UUID invoiceId) {
        return jdbc.query(POSITIONS_SQL, (rs, n) -> new PositionLine(rs.getInt(1), rs.getInt(2), rs.getBigDecimal(3), rs.getInt(4), rs.getBigDecimal(5)),
                tenantId.getValue(), invoiceId);
    }

    // ── packing slip ──────────────────────────────────────────────────────────

    static final String LOTS_SQL = """
            SELECT a.order_line_id, l.lot_number, l.expiry_date, sum(a.qty)
              FROM whse_order_lot_allocations a JOIN whse_lots l ON l.id = a.lot_id
             WHERE a.tenant_id = ? AND a.order_id = ? AND a.status <> 'RELEASED'
             GROUP BY a.order_line_id, l.lot_number, l.expiry_date
             ORDER BY l.expiry_date NULLS LAST, l.lot_number""";

    static final String SERIALS_SQL = """
            SELECT s.outbound_line_id, s.serial_number
              FROM whse_serials s JOIN whse_outbound_order_lines ol ON ol.id = s.outbound_line_id
             WHERE s.tenant_id = ? AND ol.order_id = ? ORDER BY s.serial_number""";

    static final String SLIP_LINES_SQL = """
            SELECT ol.id, i.sku, i.description, i.barcode, i.uom, ol.qty_ordered, ol.qty_ordered - ol.qty_short, ol.qty_backordered,
                   i.hazardous, i.fragile, i.temperature_class
              FROM whse_outbound_order_lines ol JOIN whse_items i ON i.id = ol.item_id
             WHERE ol.tenant_id = ? AND ol.order_id = ? ORDER BY i.sku, ol.id""";

    public List<SlipLine> slipLines(TenantId tenantId, UUID orderId) {
        UUID t = tenantId.getValue();
        Map<UUID, List<LotQty>> lots = new HashMap<>();
        jdbc.query(LOTS_SQL, rs -> {
            lots.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                    .add(new LotQty(rs.getString(2), rs.getObject(3, LocalDate.class), rs.getBigDecimal(4)));
        }, t, orderId);
        Map<UUID, List<String>> serials = new HashMap<>();
        jdbc.query(SERIALS_SQL, rs -> {
            serials.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getString(2));
        }, t, orderId);
        return jdbc.query(SLIP_LINES_SQL, (rs, n) -> {
            UUID line = rs.getObject(1, UUID.class);
            return new SlipLine(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7),
                    rs.getBigDecimal(8), lots.getOrDefault(line, List.of()), serials.getOrDefault(line, List.of()),
                    new Care(rs.getBoolean(9), rs.getBoolean(10), rs.getString(11)));
        }, t, orderId);
    }

    static final String PACKS_SQL = """
            SELECT package_no, package_type, length_mm, width_mm, height_mm, gross_kg
              FROM whse_packages WHERE tenant_id = ? AND order_id = ? ORDER BY package_no""";

    public List<Pack> packages(TenantId tenantId, UUID orderId) {
        return jdbc.query(PACKS_SQL, (rs, n) -> new Pack(rs.getInt(1), rs.getString(2), rs.getObject(3, Integer.class), rs.getObject(4, Integer.class),
                rs.getObject(5, Integer.class), rs.getBigDecimal(6)), tenantId.getValue(), orderId);
    }

    /** The warehouse an order leaves from, and its proof of delivery when there is one. */
    public record OrderExtra(String warehouse, String warehouseAddress, java.time.Instant deliveredAt, String receivedBy) {}

    static final String ORDER_SQL = """
            SELECT w.name, w.address, o.delivered_at, o.pod_received_by
              FROM whse_outbound_orders o LEFT JOIN whse_warehouses w ON w.id = o.warehouse_id
             WHERE o.tenant_id = ? AND o.id = ?""";

    public OrderExtra order(TenantId tenantId, UUID orderId) {
        return jdbc.query(ORDER_SQL, (rs, n) -> {
            java.sql.Timestamp at = rs.getTimestamp(3);
            return new OrderExtra(rs.getString(1), rs.getString(2), at == null ? null : at.toInstant(), rs.getString(4));
        }, tenantId.getValue(), orderId).stream().findFirst().orElse(new OrderExtra(null, null, null, null));
    }

    // ── dispatch manifest ─────────────────────────────────────────────────────

    /** Packages and weight of one order on a manifest; {@code grossKg} is null unless every package has been weighed. */
    public record Load(int packages, BigDecimal grossKg, String warehouse) {}

    static final String LOADS_SQL = """
            SELECT o.id, count(p.id), CASE WHEN count(p.id) = count(p.gross_kg) THEN sum(p.gross_kg) END, w.name
              FROM whse_outbound_orders o
              LEFT JOIN whse_packages p ON p.order_id = o.id
              LEFT JOIN whse_warehouses w ON w.id = o.warehouse_id
             WHERE o.tenant_id = ? AND o.manifest_id = ?
             GROUP BY o.id, w.name""";

    public Map<UUID, Load> loads(TenantId tenantId, UUID manifestId) {
        Map<UUID, Load> out = new HashMap<>();
        jdbc.query(LOADS_SQL, rs -> { out.put(rs.getObject(1, UUID.class), new Load(rs.getInt(2), rs.getBigDecimal(3), rs.getString(4))); },
                tenantId.getValue(), manifestId);
        return out;
    }

    static final String MANIFEST_LINES_SQL = """
            SELECT o.id, i.sku, i.description, i.uom, ol.qty_ordered - ol.qty_short, i.hazardous, i.fragile, i.temperature_class
              FROM whse_outbound_orders o
              JOIN whse_outbound_order_lines ol ON ol.order_id = o.id
              JOIN whse_items i ON i.id = ol.item_id
             WHERE o.tenant_id = ? AND o.manifest_id = ? AND ol.qty_ordered > ol.qty_short
             ORDER BY i.sku, ol.id""";

    public Map<UUID, List<ManifestLine>> manifestLines(TenantId tenantId, UUID manifestId) {
        Map<UUID, List<ManifestLine>> out = new HashMap<>();
        jdbc.query(MANIFEST_LINES_SQL, rs -> {
            out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new ManifestLine(rs.getString(2), rs.getString(3), rs.getString(4),
                    rs.getBigDecimal(5), new Care(rs.getBoolean(6), rs.getBoolean(7), rs.getString(8))));
        }, tenantId.getValue(), manifestId);
        return out;
    }

    // ── stock statement ───────────────────────────────────────────────────────

    /** Stock in a blocked lot is shown as blocked: it cannot be ordered, whatever its own condition says. */
    static final String STOCK_SQL = """
            SELECT i.sku, i.description, i.uom, w.name, loc.code, l.lot_number, l.expiry_date,
                   CASE WHEN inv.status = 'AVAILABLE' AND l.blocked THEN 'BLOCKED' ELSE inv.status END, inv.qty_on_hand, inv.qty_allocated
              FROM whse_inventory inv
              JOIN whse_items i ON i.id = inv.item_id
              JOIN whse_locations loc ON loc.id = inv.location_id
              LEFT JOIN whse_warehouses w ON w.id = loc.warehouse_id
              LEFT JOIN whse_lots l ON l.id = inv.lot_id
             WHERE inv.tenant_id = ? AND inv.client_id = ? AND inv.qty_on_hand > 0
             ORDER BY i.sku, i.id, l.expiry_date NULLS LAST, w.name, loc.code, inv.status""";

    public List<StockLine> stock(TenantId tenantId, UUID clientId) {
        return jdbc.query(STOCK_SQL, (rs, n) -> new StockLine(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getObject(7, LocalDate.class), rs.getString(8), rs.getBigDecimal(9), rs.getBigDecimal(10)), tenantId.getValue(), clientId);
    }

    // ── package label ─────────────────────────────────────────────────────────

    /** Where a package leaves from, who carries it, and how its own contents must be handled. */
    public record LabelExtra(String warehouse, String warehouseAddress, String carrier, String trackingNumber, Care care) {}

    static final String LABEL_SQL = """
            SELECT w.name, w.address, o.carrier, o.tracking_number,
                   coalesce(bool_or(i.hazardous), false), coalesce(bool_or(i.fragile), false),
                   max(CASE i.temperature_class WHEN 'FROZEN' THEN 'FROZEN' END),
                   max(CASE i.temperature_class WHEN 'CHILLED' THEN 'CHILLED' END),
                   max(CASE i.temperature_class WHEN 'CONTROLLED_ROOM' THEN 'CONTROLLED_ROOM' END)
              FROM whse_packages p
              JOIN whse_outbound_orders o ON o.id = p.order_id
              LEFT JOIN whse_warehouses w ON w.id = o.warehouse_id
              LEFT JOIN whse_package_items pi ON pi.package_id = p.id AND pi.qty > 0
              LEFT JOIN whse_outbound_order_lines ol ON ol.id = pi.order_line_id
              LEFT JOIN whse_items i ON i.id = ol.item_id
             WHERE p.tenant_id = ? AND p.id = ?
             GROUP BY w.name, w.address, o.carrier, o.tracking_number""";

    public LabelExtra label(TenantId tenantId, UUID packageId) {
        return jdbc.query(LABEL_SQL, (rs, n) -> {
            String temp = rs.getString(7) != null ? rs.getString(7) : rs.getString(8) != null ? rs.getString(8) : rs.getString(9);
            return new LabelExtra(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), new Care(rs.getBoolean(5), rs.getBoolean(6), temp));
        }, tenantId.getValue(), packageId).stream().findFirst().orElse(new LabelExtra(null, null, null, null, null));
    }
}
