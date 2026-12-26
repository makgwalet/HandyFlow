package za.co.handyflow.platform.agriculture.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules.RecordType;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Finds the farm a record belongs to. One tenant-scoped query per kind; the SQL is fixed here and only the ids are parameters.
 * A record that does not exist (or is another tenant's) has no farm, which the caller treats the same as a record in a farm the user
 * may not use.
 */
@Service
@RequiredArgsConstructor
public class AgFarmResolver {

    private final JdbcTemplate jdbc;

    private static final Map<RecordType, String> SQL = new EnumMap<>(RecordType.class);

    static {
        for (var e : Map.ofEntries(
                Map.entry(RecordType.ANIMAL, "ag_animals"), Map.entry(RecordType.GROUP, "ag_groups"), Map.entry(RecordType.CROP_CYCLE, "ag_crop_cycles"),
                Map.entry(RecordType.SEASON, "ag_seasons"), Map.entry(RecordType.ENTERPRISE, "ag_enterprises"),
                Map.entry(RecordType.PRODUCTION_AREA, "ag_production_areas"), Map.entry(RecordType.INVENTORY_ITEM, "ag_inventory_items"),
                Map.entry(RecordType.SALES_ALLOCATION, "ag_sales_allocations"), Map.entry(RecordType.MOVEMENT_RECORD, "ag_movement_records"),
                Map.entry(RecordType.JOB_CARD, "ag_job_cards"), Map.entry(RecordType.BUDGET, "ag_budgets")).entrySet()) {
            SQL.put(e.getKey(), "SELECT farm_id FROM " + e.getValue() + " WHERE tenant_id = ? AND id = ?");
        }
        // records of an animal or of a group (exactly one is set)
        for (var e : Map.of(
                RecordType.HEALTH_EVENT, "ag_health_events", RecordType.BREEDING_RECORD, "ag_breeding_records",
                RecordType.WEIGHT_RECORD, "ag_weight_records", RecordType.MORTALITY_RECORD, "ag_mortality_records",
                RecordType.FEED_RECORD, "ag_feed_records").entrySet()) {
            SQL.put(e.getKey(), "SELECT COALESCE(a.farm_id, g.farm_id) FROM " + e.getValue() + " r "
                    + "LEFT JOIN ag_animals a ON a.id = r.animal_id AND a.tenant_id = r.tenant_id "
                    + "LEFT JOIN ag_groups g ON g.id = r.group_id AND g.tenant_id = r.tenant_id "
                    + "WHERE r.tenant_id = ? AND r.id = ?");
        }
        // records of a crop cycle
        for (var e : Map.of(
                RecordType.SCOUTING_RECORD, "ag_scouting_records", RecordType.HARVEST_RECORD, "ag_harvest_records",
                RecordType.INPUT_APPLICATION, "ag_input_applications").entrySet()) {
            SQL.put(e.getKey(), "SELECT c.farm_id FROM " + e.getValue() + " r "
                    + "JOIN ag_crop_cycles c ON c.id = r.crop_cycle_id AND c.tenant_id = r.tenant_id "
                    + "WHERE r.tenant_id = ? AND r.id = ?");
        }
        SQL.put(RecordType.COST_ALLOCATION_GROUP,
                "SELECT farm_id FROM ag_cost_entries WHERE tenant_id = ? AND allocation_group_id = ? LIMIT 1");
        // evidence is stored by the evidence module and points at its owner
        SQL.put(RecordType.EVIDENCE,
                "SELECT COALESCE(a.farm_id, g.farm_id, c.farm_id, j.farm_id) FROM evidence e "
                        + "LEFT JOIN ag_animals a ON e.related_entity_type = 'AgAnimal' AND a.id = e.related_entity_id AND a.tenant_id = e.tenant_id "
                        + "LEFT JOIN ag_groups g ON e.related_entity_type = 'AgGroup' AND g.id = e.related_entity_id AND g.tenant_id = e.tenant_id "
                        + "LEFT JOIN ag_crop_cycles c ON e.related_entity_type = 'AgCropCycle' AND c.id = e.related_entity_id AND c.tenant_id = e.tenant_id "
                        + "LEFT JOIN ag_job_cards j ON e.related_entity_type = 'AgJobCard' AND j.id = e.related_entity_id AND j.tenant_id = e.tenant_id "
                        + "WHERE e.tenant_id = ? AND e.id = ?");
    }

    /** Every kind of record this resolver can place. A test pins that it covers every {@link RecordType}. */
    public static java.util.Set<RecordType> supported() {
        return SQL.keySet();
    }

    public Optional<UUID> farmOf(UUID tenantId, RecordType type, UUID id) {
        String sql = SQL.get(type);
        if (sql == null) return Optional.empty();
        List<UUID> rows = jdbc.query(sql, (rs, n) -> (UUID) rs.getObject(1), tenantId, id);
        return rows.stream().filter(java.util.Objects::nonNull).findFirst();
    }
}
