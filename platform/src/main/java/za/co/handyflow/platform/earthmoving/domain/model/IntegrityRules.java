package za.co.handyflow.platform.earthmoving.domain.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The database guards the Earthmoving code relies on (and its comments promise). Their migrations skip them with only a NOTICE
 * or WARNING when the database cannot create them (no btree_gist on managed Postgres, bad data for a unique index), so the
 * application checks at start-up that they exist.
 */
public final class IntegrityRules {
    private IntegrityRules() {}

    /** Guard name to what it protects. */
    public static final Map<String, String> GUARDS = new LinkedHashMap<>();
    static {
        GUARDS.put("ex_em_hire_no_overlap", "two live hire charges can cover the same days of one deployment (needs the btree_gist extension)");
        GUARDS.put("uq_earthmoving_assets_tenant_fleet_number", "two machines can share a fleet number");
        GUARDS.put("uq_em_oplogs_one_open_per_asset", "a machine can have two open shifts");
        GUARDS.put("uq_em_deployments_one_open_per_asset", "a machine can have two open hires");
    }

    /** One line per missing guard, in a fixed order. Empty when everything is in place. */
    public static List<String> missing(Set<String> present) {
        return GUARDS.entrySet().stream().filter(e -> !present.contains(e.getKey()))
                .map(e -> "Missing " + e.getKey() + ": " + e.getValue() + ".").toList();
    }
}
