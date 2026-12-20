package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** POS-9c: promotions v1. Managers keep them; the sale and the price check read the ones running today. */
@Service
@RequiredArgsConstructor
public class PosPromotionService {

    public record Item(UUID catalogueItemId, String name) {}
    public record Save(String name, BigDecimal discountPct, BigDecimal minQty, boolean allItems, List<Item> items, LocalDate startsOn, LocalDate endsOn, Boolean active) {}
    public record View(UUID id, String name, BigDecimal discountPct, BigDecimal minQty, boolean allItems, List<Item> items, LocalDate startsOn, LocalDate endsOn,
                       boolean active, boolean runningToday) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public List<View> list(TenantId t, LocalDate today) {
        Map<UUID, List<Item>> items = new HashMap<>();
        jdbc.query("SELECT promotion_id, catalogue_item_id, item_name FROM pos_promotion_items WHERE tenant_id = ?",
                rs -> { items.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Item(rs.getObject(2, UUID.class), rs.getString(3))); }, t.getValue());
        return jdbc.query("SELECT id, name, discount_pct, min_qty, all_items, starts_on, ends_on, active FROM pos_promotions WHERE tenant_id = ? ORDER BY active DESC, starts_on DESC, name LIMIT 200",
                (rs, i) -> {
                    UUID id = rs.getObject(1, UUID.class);
                    LocalDate from = rs.getDate(6).toLocalDate(), to = rs.getDate(7) == null ? null : rs.getDate(7).toLocalDate();
                    boolean active = rs.getBoolean(8);
                    boolean running = active && !today.isBefore(from) && (to == null || !today.isAfter(to));
                    return new View(id, rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBoolean(5), items.getOrDefault(id, List.of()), from, to, active, running);
                }, t.getValue());
    }

    /** What the sale needs: the promotions that are switched on and not over (the rule checks the start day). */
    @Transactional(readOnly = true)
    List<PosPromotionRules.Promo> active(TenantId t, LocalDate today) {
        Map<UUID, Set<UUID>> items = new HashMap<>();
        jdbc.query("SELECT i.promotion_id, i.catalogue_item_id FROM pos_promotion_items i JOIN pos_promotions p ON p.id = i.promotion_id "
                        + "WHERE p.tenant_id = ? AND p.active AND (p.ends_on IS NULL OR p.ends_on >= ?)",
                rs -> { items.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashSet<>()).add(rs.getObject(2, UUID.class)); }, t.getValue(), Date.valueOf(today));
        return jdbc.query("SELECT id, name, discount_pct, min_qty, all_items, starts_on, ends_on FROM pos_promotions WHERE tenant_id = ? AND active AND (ends_on IS NULL OR ends_on >= ?)",
                (rs, i) -> new PosPromotionRules.Promo(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBoolean(5),
                        items.getOrDefault(rs.getObject(1, UUID.class), Set.of()), rs.getDate(6).toLocalDate(), rs.getDate(7) == null ? null : rs.getDate(7).toLocalDate()),
                t.getValue(), Date.valueOf(today));
    }

    @Transactional
    public View create(TenantId t, UUID by, String byName, Save req, LocalDate today) {
        check(req);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO pos_promotions (id, tenant_id, name, discount_pct, min_qty, all_items, starts_on, ends_on, active, created_by, created_by_name) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), req.name().trim(), req.discountPct(), req.minQty(), req.allItems(), Date.valueOf(req.startsOn()),
                req.endsOn() == null ? null : Date.valueOf(req.endsOn()), req.active() == null || req.active(), by, byName);
        writeItems(t, id, req);
        trail.record(t, "POS_PROMOTION_CREATED", "POS_PROMOTION", id, null, Map.of("name", req.name().trim(), "pct", req.discountPct()));
        return one(t, id, today);
    }

    @Transactional
    public View update(TenantId t, UUID id, Save req, LocalDate today) {
        check(req);
        int n = jdbc.update("UPDATE pos_promotions SET name = ?, discount_pct = ?, min_qty = ?, all_items = ?, starts_on = ?, ends_on = ?, active = ?, updated_at = now() WHERE id = ? AND tenant_id = ?",
                req.name().trim(), req.discountPct(), req.minQty(), req.allItems(), Date.valueOf(req.startsOn()),
                req.endsOn() == null ? null : Date.valueOf(req.endsOn()), req.active() == null || req.active(), id, t.getValue());
        if (n == 0) throw new NotFoundException("Promotion not found");
        jdbc.update("DELETE FROM pos_promotion_items WHERE promotion_id = ? AND tenant_id = ?", id, t.getValue());
        writeItems(t, id, req);
        trail.record(t, "POS_PROMOTION_CHANGED", "POS_PROMOTION", id, null, Map.of("name", req.name().trim(), "pct", req.discountPct(), "active", req.active() == null || req.active()));
        return one(t, id, today);
    }

    /** Switches one promotion off (it is kept for the record; sales already made keep their discount). */
    @Transactional
    public View stop(TenantId t, UUID id, LocalDate today) {
        int n = jdbc.update("UPDATE pos_promotions SET active = false, updated_at = now() WHERE id = ? AND tenant_id = ?", id, t.getValue());
        if (n == 0) throw new NotFoundException("Promotion not found");
        trail.record(t, "POS_PROMOTION_STOPPED", "POS_PROMOTION", id, null, Map.of());
        return one(t, id, today);
    }

    private View one(TenantId t, UUID id, LocalDate today) {
        return list(t, today).stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow(() -> new NotFoundException("Promotion not found"));
    }

    private void check(Save req) {
        if (req == null) throw new HandyFlowException("Enter the promotion", HttpStatus.BAD_REQUEST, "POS_PROMOTION_INVALID");
        int n = req.items() == null ? 0 : (int) req.items().stream().filter(i -> i != null && i.catalogueItemId() != null).count();
        String bad = PosPromotionRules.problem(req.name(), req.discountPct(), req.minQty(), req.allItems(), n, req.startsOn(), req.endsOn());
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "POS_PROMOTION_INVALID");
    }

    private void writeItems(TenantId t, UUID id, Save req) {
        if (req.allItems() || req.items() == null) return;
        Set<UUID> seen = new HashSet<>();
        for (Item i : req.items()) {
            if (i == null || i.catalogueItemId() == null || !seen.add(i.catalogueItemId())) continue;
            jdbc.update("INSERT INTO pos_promotion_items (promotion_id, tenant_id, catalogue_item_id, item_name) VALUES (?,?,?,?)", id, t.getValue(), i.catalogueItemId(),
                    i.name() == null ? null : i.name().substring(0, Math.min(255, i.name().length())));
        }
    }
}
