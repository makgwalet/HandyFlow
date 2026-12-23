package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Kitting: recipes for kit items and kit builds. A build takes good, unallocated components out of locations (KIT_USE ledger rows) and puts the finished
 * kits into a location (a KIT_BUILD row), all in one warehouse. A finished build is never edited; it keeps the components it actually used. Every step is audited.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseKitService {

    private static final String SEQUENCE = "WAREHOUSING_KIT";
    private static final String REFERENCE_TYPE = "KIT_BUILD";
    private static final String UNKIT_SEQUENCE = "WAREHOUSING_UNKIT";
    private static final String UNKIT_REFERENCE_TYPE = "KIT_UNBUILD";

    private final JdbcTemplate jdbc;
    private final WhseInventoryService inventory;
    private final TenantSequenceService sequences;

    public record NewRecipeLine(UUID componentItemId, BigDecimal qtyPerKit) {}
    public record NewPick(UUID componentItemId, UUID lotId, UUID locationId, BigDecimal qty) {}
    public record RecipeLineView(UUID componentItemId, String sku, String description, BigDecimal qtyPerKit) {}
    public record Recipe(UUID id, UUID clientId, String clientName, UUID kitItemId, String kitSku, String kitDescription, boolean active, List<RecipeLineView> lines) {}
    public record BuildLineView(UUID componentItemId, String sku, UUID lotId, String lotNumber, UUID locationId, String locationCode, BigDecimal qtyUsed) {}
    public record Build(UUID id, String number, UUID recipeId, UUID clientId, String clientName, UUID kitItemId, String kitSku, BigDecimal qtyKits,
                        UUID kitLocationId, String kitLocationCode, String notes, Instant builtAt, List<BuildLineView> lines, BigDecimal qtyUnbuilt) {}
    public record NewReturn(UUID componentItemId, UUID lotId, UUID locationId) {}
    public record UnbuildLineView(UUID componentItemId, String sku, UUID lotId, String lotNumber, UUID locationId, String locationCode, BigDecimal qtyReturned) {}
    public record Unbuild(UUID id, String number, UUID buildId, String buildNumber, String kitSku, BigDecimal qtyKits, UUID fromLocationId, String fromLocationCode,
                          String notes, Instant doneAt, List<UnbuildLineView> lines) {}

    private void needActor(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
    }

    private void audit(UUID tenant, UUID actor, String action, String itemType, UUID itemId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, ?, ?, ?::jsonb)",
                tenant, actor, name, action, itemType, itemId, json);
    }

    private record ItemFacts(String sku, boolean lotTracked, boolean serialTracked) {}

    private ItemFacts item(UUID t, UUID clientId, UUID itemId) {
        List<ItemFacts> r = jdbc.query("SELECT sku, lot_tracked, serial_tracked FROM whse_items WHERE id = ? AND tenant_id = ? AND client_id = ? AND active AND deleted_at IS NULL",
                (rs, i) -> new ItemFacts(rs.getString(1), rs.getBoolean(2), rs.getBoolean(3)), itemId, t, clientId);
        if (r.isEmpty()) throw new IllegalArgumentException("An item on the list was not found for this client, or is not active.");
        return r.get(0);
    }

    // ── Recipes ───────────────────────────────────────────────────────────

    /** Creates the recipe for a kit item, or replaces its components when there is one already. Past builds keep what they used. */
    @Transactional
    public Recipe saveRecipe(TenantId tenantId, UUID clientId, UUID kitItemId, List<NewRecipeLine> newLines, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        List<WhseKitRules.RecipeLine> lines = newLines == null ? List.of() : newLines.stream().map(l -> new WhseKitRules.RecipeLine(l.componentItemId(), l.qtyPerKit())).toList();
        WhseKitRules.checkRecipe(kitItemId, lines);
        Integer client = jdbc.queryForObject("SELECT count(*) FROM whse_clients WHERE id = ? AND tenant_id = ?", Integer.class, clientId, t);
        if (client == null || client == 0) throw new ResourceNotFoundException("Client", String.valueOf(clientId));
        ItemFacts kit = item(t, clientId, kitItemId);
        WhseKitRules.checkKitItem(kit.sku(), kit.lotTracked(), kit.serialTracked());
        for (NewRecipeLine l : newLines) {
            ItemFacts c = item(t, clientId, l.componentItemId());
            if (c.serialTracked()) throw new IllegalArgumentException(c.sku() + " is serial-tracked. Serial-tracked items cannot be used as kit components yet.");
        }
        List<UUID> existing = jdbc.query("SELECT id FROM whse_kit_recipes WHERE tenant_id = ? AND client_id = ? AND kit_item_id = ? FOR UPDATE",
                (rs, i) -> rs.getObject(1, UUID.class), t, clientId, kitItemId);
        UUID id;
        boolean changed = !existing.isEmpty();
        if (changed) {
            id = existing.get(0);
            jdbc.update("DELETE FROM whse_kit_recipe_lines WHERE recipe_id = ? AND tenant_id = ?", id, t);
            jdbc.update("UPDATE whse_kit_recipes SET active = TRUE, updated_at = now() WHERE id = ? AND tenant_id = ?", id, t);
        } else {
            id = UUID.randomUUID();
            jdbc.update("INSERT INTO whse_kit_recipes (id, tenant_id, client_id, kit_item_id, created_by) VALUES (?, ?, ?, ?, ?)", id, t, clientId, kitItemId, actor);
        }
        for (NewRecipeLine l : newLines) {
            jdbc.update("INSERT INTO whse_kit_recipe_lines (id, tenant_id, recipe_id, component_item_id, qty_per_kit) VALUES (?, ?, ?, ?, ?)", UUID.randomUUID(), t, id, l.componentItemId(), l.qtyPerKit());
        }
        audit(t, actor, changed ? "WHSE_KIT_RECIPE_CHANGED" : "WHSE_KIT_RECIPE_CREATED", "WHSE_KIT_RECIPE", id, "{\"components\":" + newLines.size() + "}");
        log.info("[Warehousing] kit recipe {} tenant={} by={} components={}", changed ? "changed" : "created", t, actor, newLines.size());
        return recipe(tenantId, id);
    }

    @Transactional
    public Recipe setActive(TenantId tenantId, UUID recipeId, boolean active, UUID actor) {
        needActor(actor);
        int n = jdbc.update("UPDATE whse_kit_recipes SET active = ?, updated_at = now() WHERE id = ? AND tenant_id = ?", active, recipeId, tenantId.getValue());
        if (n == 0) throw new ResourceNotFoundException("Kit recipe", recipeId.toString());
        audit(tenantId.getValue(), actor, active ? "WHSE_KIT_RECIPE_ON" : "WHSE_KIT_RECIPE_OFF", "WHSE_KIT_RECIPE", recipeId, "{\"active\":" + active + "}");
        return recipe(tenantId, recipeId);
    }

    @Transactional(readOnly = true)
    public Recipe recipe(TenantId tenantId, UUID id) {
        List<Recipe> r = recipes(tenantId, null, id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Kit recipe", id.toString());
        return r.get(0);
    }

    @Transactional(readOnly = true)
    public List<Recipe> recipes(TenantId tenantId, UUID clientId) { return recipes(tenantId, clientId, null); }

    private List<Recipe> recipes(TenantId tenantId, UUID clientId, UUID id) {
        UUID t = tenantId.getValue();
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.client_id, c.trading_name, r.kit_item_id, i.sku, i.description, r.active
                  FROM whse_kit_recipes r JOIN whse_clients c ON c.id = r.client_id JOIN whse_items i ON i.id = r.kit_item_id
                 WHERE r.tenant_id = ?""");
        List<Object> args = new java.util.ArrayList<>(List.of(t));
        if (clientId != null) { sql.append(" AND r.client_id = ?"); args.add(clientId); }
        if (id != null) { sql.append(" AND r.id = ?"); args.add(id); }
        sql.append(" ORDER BY i.sku LIMIT 500");
        return jdbc.query(sql.toString(), (rs, n) -> {
            UUID rid = rs.getObject(1, UUID.class);
            List<RecipeLineView> lines = jdbc.query("""
                    SELECT l.component_item_id, i.sku, i.description, l.qty_per_kit FROM whse_kit_recipe_lines l JOIN whse_items i ON i.id = l.component_item_id
                     WHERE l.recipe_id = ? AND l.tenant_id = ? ORDER BY i.sku""",
                    (r2, k) -> new RecipeLineView(r2.getObject(1, UUID.class), r2.getString(2), r2.getString(3), r2.getBigDecimal(4)), rid, t);
            return new Recipe(rid, rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getBoolean(7), lines);
        }, args.toArray());
    }

    // ── Builds ────────────────────────────────────────────────────────────

    @Transactional
    public Build build(TenantId tenantId, UUID recipeId, BigDecimal kits, UUID kitLocationId, String notes, List<NewPick> newPicks, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        if (notes != null && notes.length() > 1000) throw new IllegalArgumentException("The notes can be at most 1000 characters.");
        WhseKitRules.checkKits(kits);
        List<Object[]> head = jdbc.query("SELECT client_id, kit_item_id, active FROM whse_kit_recipes WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBoolean(3)}, recipeId, t);
        if (head.isEmpty()) throw new ResourceNotFoundException("Kit recipe", recipeId.toString());
        UUID clientId = (UUID) head.get(0)[0], kitItemId = (UUID) head.get(0)[1];
        if (!(Boolean) head.get(0)[2]) throw new IllegalStateException("This kit recipe is switched off. Switch it on to build kits.");
        List<WhseKitRules.RecipeLine> recipe = jdbc.query("SELECT component_item_id, qty_per_kit FROM whse_kit_recipe_lines WHERE recipe_id = ? AND tenant_id = ?",
                (rs, i) -> new WhseKitRules.RecipeLine(rs.getObject(1, UUID.class), rs.getBigDecimal(2)), recipeId, t);
        List<WhseKitRules.Pick> picks = newPicks == null ? List.of() : newPicks.stream().map(p -> new WhseKitRules.Pick(p.componentItemId(), p.lotId(), p.locationId(), p.qty())).toList();
        WhseKitRules.checkPicks(recipe, kits, picks);
        ItemFacts kit = item(t, clientId, kitItemId);
        WhseKitRules.checkKitItem(kit.sku(), kit.lotTracked(), kit.serialTracked());
        for (NewPick p : newPicks) {
            ItemFacts c = item(t, clientId, p.componentItemId());
            WhseTransferRules.checkItem(c.sku(), c.lotTracked(), c.serialTracked(), p.lotId());
            if (p.lotId() != null) {
                Integer lot = jdbc.queryForObject("SELECT count(*) FROM whse_lots WHERE id = ? AND tenant_id = ? AND client_id = ? AND item_id = ?", Integer.class, p.lotId(), t, clientId, p.componentItemId());
                if (lot == null || lot == 0) throw new IllegalArgumentException("The lot chosen for " + c.sku() + " was not found.");
            }
        }
        Set<UUID> warehouses = new HashSet<>();
        warehouses.add(warehouseOf(t, kitLocationId));
        for (NewPick p : newPicks) warehouses.add(warehouseOf(t, p.locationId()));
        WhseKitRules.checkOneWarehouse(warehouses);

        UUID id = UUID.randomUUID();
        String number = WhseKitRules.numberFor(sequences.nextValue(tenantId, SEQUENCE));
        jdbc.update("INSERT INTO whse_kit_builds (id, tenant_id, number, recipe_id, client_id, kit_item_id, qty_kits, kit_location_id, notes, built_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, t, number, recipeId, clientId, kitItemId, kits, kitLocationId, notes == null || notes.isBlank() ? null : notes.strip(), actor);
        int n = 0;
        for (NewPick p : newPicks) {
            n++;
            inventory.removeForKit(tenantId, clientId, p.componentItemId(), p.locationId(), p.lotId(), p.qty(), REFERENCE_TYPE, id, number,
                    "Used in kit build " + number, actor, "KIT:" + id + ":USE:" + n);
            jdbc.update("INSERT INTO whse_kit_build_lines (id, tenant_id, build_id, component_item_id, lot_id, location_id, qty_used) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), t, id, p.componentItemId(), p.lotId(), p.locationId(), p.qty());
        }
        inventory.addFromKit(tenantId, clientId, kitItemId, kitLocationId, kits, REFERENCE_TYPE, id, number, "Built in kit build " + number, actor, "KIT:" + id + ":BUILD");
        audit(t, actor, "WHSE_KIT_BUILT", "WHSE_KIT_BUILD", id, "{\"number\":\"" + number + "\",\"kits\":" + kits.stripTrailingZeros().toPlainString() + "}");
        log.info("[Warehousing] WHSE_KIT_BUILT tenant={} by={} build={} kits={}", t, actor, number, kits);
        return build(tenantId, id);
    }

    private UUID warehouseOf(UUID t, UUID locationId) {
        if (locationId == null) throw new IllegalArgumentException("Choose a location.");
        List<UUID> r = jdbc.query("SELECT warehouse_id FROM whse_locations WHERE id = ? AND tenant_id = ? AND active AND deleted_at IS NULL", (rs, i) -> rs.getObject(1, UUID.class), locationId, t);
        if (r.isEmpty()) throw new IllegalArgumentException("A chosen location was not found or is not active.");
        return r.get(0);
    }

    @Transactional(readOnly = true)
    public Build build(TenantId tenantId, UUID id) {
        List<Build> r = builds(tenantId, id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Kit build", id.toString());
        return r.get(0);
    }

    @Transactional(readOnly = true)
    public List<Build> builds(TenantId tenantId) { return builds(tenantId, null); }

    private List<Build> builds(TenantId tenantId, UUID id) {
        UUID t = tenantId.getValue();
        String filter = id == null ? "" : " AND b.id = ?";
        Object[] args = id == null ? new Object[]{t} : new Object[]{t, id};
        return jdbc.query("""
                SELECT b.id, b.number, b.recipe_id, b.client_id, c.trading_name, b.kit_item_id, i.sku, b.qty_kits, b.kit_location_id, loc.code, b.notes, b.built_at,
                       (SELECT coalesce(sum(u.qty_kits), 0) FROM whse_kit_unbuilds u WHERE u.build_id = b.id AND u.tenant_id = b.tenant_id)
                  FROM whse_kit_builds b JOIN whse_clients c ON c.id = b.client_id JOIN whse_items i ON i.id = b.kit_item_id JOIN whse_locations loc ON loc.id = b.kit_location_id
                 WHERE b.tenant_id = ?""" + filter + " ORDER BY b.built_at DESC LIMIT 200", (rs, n) -> {
            UUID bid = rs.getObject(1, UUID.class);
            List<BuildLineView> lines = jdbc.query("""
                    SELECT l.component_item_id, i.sku, l.lot_id, lt.lot_number, l.location_id, loc.code, l.qty_used
                      FROM whse_kit_build_lines l JOIN whse_items i ON i.id = l.component_item_id LEFT JOIN whse_lots lt ON lt.id = l.lot_id JOIN whse_locations loc ON loc.id = l.location_id
                     WHERE l.build_id = ? AND l.tenant_id = ? ORDER BY i.sku, l.id""",
                    (r2, k) -> new BuildLineView(r2.getObject(1, UUID.class), r2.getString(2), r2.getObject(3, UUID.class), r2.getString(4), r2.getObject(5, UUID.class), r2.getString(6), r2.getBigDecimal(7)), bid, t);
            return new Build(bid, rs.getString(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7),
                    rs.getBigDecimal(8), rs.getObject(9, UUID.class), rs.getString(10), rs.getString(11), rs.getTimestamp(12).toInstant(), lines, rs.getBigDecimal(13));
        }, args);
    }

    // ── Taking kits apart ─────────────────────────────────────────────────

    /** Takes part or all of a finished build apart: the kits leave a location, each component comes back in its own lot. All or nothing. */
    @Transactional
    public Unbuild unbuild(TenantId tenantId, UUID buildId, BigDecimal kits, UUID fromLocationId, String notes, List<NewReturn> newReturns, UUID actor) {
        needActor(actor);
        UUID t = tenantId.getValue();
        if (notes != null && notes.length() > 1000) throw new IllegalArgumentException("The notes can be at most 1000 characters.");
        WhseKitRules.checkKits(kits);
        List<Object[]> head = jdbc.query("SELECT number, client_id, kit_item_id, qty_kits FROM whse_kit_builds WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBigDecimal(4)}, buildId, t);
        if (head.isEmpty()) throw new ResourceNotFoundException("Kit build", buildId.toString());
        String buildNumber = (String) head.get(0)[0];
        UUID clientId = (UUID) head.get(0)[1], kitItemId = (UUID) head.get(0)[2];
        BigDecimal built = (BigDecimal) head.get(0)[3];
        BigDecimal already = jdbc.queryForObject("SELECT coalesce(sum(qty_kits), 0) FROM whse_kit_unbuilds WHERE build_id = ? AND tenant_id = ?", BigDecimal.class, buildId, t);
        WhseKitRules.checkUnkits(kits, built, already);
        List<Object[]> used = jdbc.query("SELECT component_item_id, lot_id, sum(qty_used) FROM whse_kit_build_lines WHERE build_id = ? AND tenant_id = ? GROUP BY component_item_id, lot_id",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBigDecimal(3)}, buildId, t);
        Set<String> groups = new HashSet<>();
        for (Object[] u : used) groups.add(WhseKitRules.groupKey((UUID) u[0], (UUID) u[1]));
        List<WhseKitRules.Return> returns = newReturns == null ? List.of() : newReturns.stream().map(r -> new WhseKitRules.Return(r.componentItemId(), r.lotId(), r.locationId())).toList();
        WhseKitRules.checkReturns(groups, returns);
        Set<UUID> warehouses = new HashSet<>();
        warehouses.add(warehouseOf(t, fromLocationId));
        for (NewReturn r : newReturns) warehouses.add(warehouseOf(t, r.locationId()));
        WhseKitRules.checkOneWarehouse(warehouses);

        UUID id = UUID.randomUUID();
        String number = WhseKitRules.unNumberFor(sequences.nextValue(tenantId, UNKIT_SEQUENCE));
        jdbc.update("INSERT INTO whse_kit_unbuilds (id, tenant_id, number, build_id, qty_kits, from_location_id, notes, done_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, t, number, buildId, kits, fromLocationId, notes == null || notes.isBlank() ? null : notes.strip(), actor);
        inventory.removeForUnkit(tenantId, clientId, kitItemId, fromLocationId, kits, UNKIT_REFERENCE_TYPE, id, number, "Taken apart in " + number, actor, "UKT:" + id + ":KITS");
        int n = 0;
        for (Object[] u : used) {
            n++;
            UUID item = (UUID) u[0], lot = (UUID) u[1];
            UUID where = newReturns.stream().filter(r -> r.componentItemId().equals(item) && java.util.Objects.equals(r.lotId(), lot)).findFirst().orElseThrow().locationId();
            BigDecimal back = WhseKitRules.share((BigDecimal) u[2], built, kits);
            inventory.addFromUnkit(tenantId, clientId, item, where, lot, back, UNKIT_REFERENCE_TYPE, id, number, "Returned from " + number, actor, "UKT:" + id + ":RET:" + n);
            jdbc.update("INSERT INTO whse_kit_unbuild_lines (id, tenant_id, unbuild_id, component_item_id, lot_id, location_id, qty_returned) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), t, id, item, lot, where, back);
        }
        audit(t, actor, "WHSE_KIT_UNBUILT", "WHSE_KIT_UNBUILD", id, "{\"number\":\"" + number + "\",\"build\":\"" + buildNumber + "\",\"kits\":" + kits.stripTrailingZeros().toPlainString() + "}");
        log.info("[Warehousing] WHSE_KIT_UNBUILT tenant={} by={} unbuild={} build={} kits={}", t, actor, number, buildNumber, kits);
        return unbuilds(tenantId, id).get(0);
    }

    @Transactional(readOnly = true)
    public List<Unbuild> unbuilds(TenantId tenantId) { return unbuilds(tenantId, null); }

    private List<Unbuild> unbuilds(TenantId tenantId, UUID id) {
        UUID t = tenantId.getValue();
        String filter = id == null ? "" : " AND u.id = ?";
        Object[] args = id == null ? new Object[]{t} : new Object[]{t, id};
        return jdbc.query("""
                SELECT u.id, u.number, u.build_id, b.number, i.sku, u.qty_kits, u.from_location_id, loc.code, u.notes, u.done_at
                  FROM whse_kit_unbuilds u JOIN whse_kit_builds b ON b.id = u.build_id JOIN whse_items i ON i.id = b.kit_item_id JOIN whse_locations loc ON loc.id = u.from_location_id
                 WHERE u.tenant_id = ?""" + filter + " ORDER BY u.done_at DESC LIMIT 200", (rs, n) -> {
            UUID uid = rs.getObject(1, UUID.class);
            List<UnbuildLineView> lines = jdbc.query("""
                    SELECT l.component_item_id, i.sku, l.lot_id, lt.lot_number, l.location_id, loc.code, l.qty_returned
                      FROM whse_kit_unbuild_lines l JOIN whse_items i ON i.id = l.component_item_id LEFT JOIN whse_lots lt ON lt.id = l.lot_id JOIN whse_locations loc ON loc.id = l.location_id
                     WHERE l.unbuild_id = ? AND l.tenant_id = ? ORDER BY i.sku, l.id""",
                    (r2, k) -> new UnbuildLineView(r2.getObject(1, UUID.class), r2.getString(2), r2.getObject(3, UUID.class), r2.getString(4), r2.getObject(5, UUID.class), r2.getString(6), r2.getBigDecimal(7)), uid, t);
            return new Unbuild(uid, rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getObject(7, UUID.class), rs.getString(8),
                    rs.getString(9), rs.getTimestamp(10).toInstant(), lines);
        }, args);
    }
}
