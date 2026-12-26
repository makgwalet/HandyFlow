package za.co.handyflow.platform.agriculture.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reads an Agriculture URL and says which farm it touches: a farm named in the path, a record that belongs to a farm (to be looked up),
 * a shared catalogue that belongs to no farm, or something the check does not know. Pure, no database.
 * See docs/agriculture/AGRICULTURE-FARM-ACCESS-AUDIT-2026-12-17.md. A new route that this class cannot place is refused for a restricted
 * user, and the coverage test fails until it is placed here.
 */
public final class AgFarmRouteRules {

    private AgFarmRouteRules() {}

    public enum Kind {
        /** A shared catalogue or a tenant-wide setting. Belongs to no farm. */
        EXEMPT,
        /** /farms: the list is filtered by the service; creating is for unrestricted users only. */
        COLLECTION,
        /** A figure that adds up several farms (dashboard, trends, profitability overview). */
        SUMMARY,
        /** The path names the farm. */
        FARM,
        /** The path names a record of a farm; the farm must be looked up. */
        RECORD,
        /** /farm-access: where an owner sets which farms a user may use. Never for a restricted user. */
        ACCESS,
        /** The check does not know this URL. */
        UNKNOWN
    }

    public enum RecordType {
        ANIMAL, GROUP, CROP_CYCLE, SEASON, ENTERPRISE, PRODUCTION_AREA, INVENTORY_ITEM, SALES_ALLOCATION, MOVEMENT_RECORD,
        HEALTH_EVENT, BREEDING_RECORD, SCOUTING_RECORD, WEIGHT_RECORD, MORTALITY_RECORD, FEED_RECORD, HARVEST_RECORD, INPUT_APPLICATION,
        COST_ALLOCATION_GROUP, EVIDENCE, JOB_CARD, BUDGET
    }

    /** For FARM the id is the farm; for RECORD each id is a record of {@code record}. */
    public record Target(Kind kind, RecordType record, List<UUID> ids) {
        public Target { ids = List.copyOf(ids == null ? List.of() : ids); }
    }

    public static final int MAX_AUDIT_IDS = 200;
    private static final String BASE = "/api/v1/agriculture";

    private static final Map<String, RecordType> AUDIT_TYPES = Map.ofEntries(
            Map.entry("animals", RecordType.ANIMAL), Map.entry("groups", RecordType.GROUP),
            Map.entry("health-events", RecordType.HEALTH_EVENT), Map.entry("breeding-records", RecordType.BREEDING_RECORD),
            Map.entry("inventory-items", RecordType.INVENTORY_ITEM), Map.entry("crop-cycles", RecordType.CROP_CYCLE),
            Map.entry("weights", RecordType.WEIGHT_RECORD), Map.entry("mortality", RecordType.MORTALITY_RECORD),
            Map.entry("movements", RecordType.MOVEMENT_RECORD), Map.entry("feed-records", RecordType.FEED_RECORD),
            Map.entry("scouting", RecordType.SCOUTING_RECORD), Map.entry("harvests", RecordType.HARVEST_RECORD),
            Map.entry("input-applications", RecordType.INPUT_APPLICATION));

    /** The first path segment of a record URL, and what it is a record of. */
    private static final Map<String, RecordType> SEGMENT_RECORDS = Map.ofEntries(
            Map.entry("animals", RecordType.ANIMAL), Map.entry("groups", RecordType.GROUP),
            Map.entry("crop-cycles", RecordType.CROP_CYCLE), Map.entry("seasons", RecordType.SEASON),
            Map.entry("enterprises", RecordType.ENTERPRISE), Map.entry("production-areas", RecordType.PRODUCTION_AREA),
            Map.entry("inventory-items", RecordType.INVENTORY_ITEM), Map.entry("sales-allocations", RecordType.SALES_ALLOCATION),
            Map.entry("movement-records", RecordType.MOVEMENT_RECORD), Map.entry("health-events", RecordType.HEALTH_EVENT),
            Map.entry("breeding-records", RecordType.BREEDING_RECORD), Map.entry("scouting-records", RecordType.SCOUTING_RECORD),
            Map.entry("job-cards", RecordType.JOB_CARD), Map.entry("budgets", RecordType.BUDGET));

    private static final Target UNKNOWN = new Target(Kind.UNKNOWN, null, List.of());
    private static Target of(Kind k) { return new Target(k, null, List.of()); }

    /**
     * @param path     the request URI (a context path or a query string is tolerated)
     * @param idsParam the value of the {@code ids} query parameter (comma separated), or null; only the audit list route uses it
     */
    public static Target parse(String path, String idsParam) {
        if (path == null) return UNKNOWN;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        int at = path.indexOf(BASE);
        if (at < 0) return UNKNOWN;
        List<String> s = new ArrayList<>();
        for (String part : path.substring(at + BASE.length()).split("/")) if (!part.isEmpty()) s.add(part);
        if (s.isEmpty()) return UNKNOWN;

        switch (s.get(0)) {
            case "farms" -> {
                if (s.size() == 1) return of(Kind.COLLECTION);
                UUID id = uuid(s.get(1));
                return id == null ? UNKNOWN : new Target(Kind.FARM, null, List.of(id));
            }
            case "farm-access" -> { return s.size() == 1 ? of(Kind.ACCESS) : UNKNOWN; }
            case "role-templates" -> { return s.size() == 1 ? of(Kind.EXEMPT) : UNKNOWN; }
            case "species", "crop-types", "suppliers" -> { return of(Kind.EXEMPT); }
            case "finance" -> { return s.size() == 2 && (s.get(1).equals("settings") || s.get(1).equals("equipment")) ? of(Kind.EXEMPT) : UNKNOWN; }
            case "dashboard", "trends" -> { return of(Kind.SUMMARY); }
            // the job card list: the service shows only the farms the person may use (and checks ?farmId=); one card is a record below
            case "job-cards" -> { if (s.size() == 1) return of(Kind.SUMMARY); }
            case "profitability" -> { return s.size() == 2 && s.get(1).equals("overview") ? of(Kind.SUMMARY) : UNKNOWN; }
            case "audit" -> { return audit(s, idsParam); }
            case "cost-entries" -> {
                UUID id = s.size() >= 3 && s.get(1).equals("groups") ? uuid(s.get(2)) : null;
                return id == null ? UNKNOWN : new Target(Kind.RECORD, RecordType.COST_ALLOCATION_GROUP, List.of(id));
            }
            default -> { /* record routes below */ }
        }

        RecordType type = SEGMENT_RECORDS.get(s.get(0));
        if (type == null || s.size() < 2) return UNKNOWN;
        if (s.get(1).equals("evidence") && s.size() >= 3 && List.of("animals", "groups", "crop-cycles", "job-cards").contains(s.get(0))) {
            UUID id = uuid(s.get(2));
            return id == null ? UNKNOWN : new Target(Kind.RECORD, RecordType.EVIDENCE, List.of(id));
        }
        UUID id = uuid(s.get(1));
        return id == null ? UNKNOWN : new Target(Kind.RECORD, type, List.of(id));
    }

    private static Target audit(List<String> s, String idsParam) {
        RecordType type = s.size() >= 2 ? AUDIT_TYPES.get(s.get(1)) : null;
        if (type == null) return UNKNOWN;
        if (s.size() == 3) {
            UUID id = uuid(s.get(2));
            return id == null ? UNKNOWN : new Target(Kind.RECORD, type, List.of(id));
        }
        if (s.size() != 2 || idsParam == null || idsParam.isBlank()) return UNKNOWN;
        List<UUID> ids = new ArrayList<>();
        for (String part : idsParam.split(",")) {
            UUID id = uuid(part.trim());
            if (id == null) return UNKNOWN;
            ids.add(id);
        }
        return ids.isEmpty() || ids.size() > MAX_AUDIT_IDS ? UNKNOWN : new Target(Kind.RECORD, type, ids);
    }

    private static UUID uuid(String s) {
        try { return s.length() == 36 ? UUID.fromString(s) : null; } catch (IllegalArgumentException e) { return null; }
    }
}
